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


package io.github.carlos_emr.carlos.log;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.DeamonThreadFactory;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

public class LogAction {
    private static Logger logger = MiscUtils.getLogger();
    private static volatile OscarLogDao oscarLogDao;
    private static ExecutorService executorService = createExecutorService();
    private static final int EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS = 5;
    private static final int MAX_AUDIT_BATCH_SIZE = 500;

    private static ExecutorService createExecutorService() {
        // Bounded pool at normal priority (was Executors.newCachedThreadPool at Thread.MAX_PRIORITY,
        // which is unbounded): an audit-write burst or a database slowdown must not spawn an unbounded
        // number of top-priority threads that exhaust memory/the DB pool and starve request threads.
        // On saturation AbortPolicy throws RejectedExecutionException, which executeAsync() catches and
        // handles by writing the audit entry synchronously — so no audit event is silently dropped.
        int maxThreads = Math.max(2, Runtime.getRuntime().availableProcessors());
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                2, maxThreads,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1000),
                new DeamonThreadFactory(LogAction.class.getSimpleName() + ".executorService", Thread.NORM_PRIORITY),
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    static void setExecutorServiceForTesting(ExecutorService testExecutorService) {
        executorService = testExecutorService;
    }

    static void resetExecutorServiceForTesting() {
        executorService.shutdownNow();
        executorService = createExecutorService();
    }

    static void setOscarLogDaoForTesting(OscarLogDao testOscarLogDao) {
        oscarLogDao = testOscarLogDao;
    }

    private static OscarLogDao getOscarLogDao() {
        OscarLogDao localDao = oscarLogDao;
        if (localDao == null) {
            synchronized (LogAction.class) {
                localDao = oscarLogDao;
                if (localDao == null) {
                    localDao = (OscarLogDao) SpringUtils.getBean(OscarLogDao.class);
                    oscarLogDao = localDao;
                }
            }
        }
        return localDao;
    }

    /**
     * Gracefully shuts down the shared audit-log executor during webapp shutdown.
     * Waits up to the configured timeout, logs any queued tasks dropped by
     * {@code shutdownNow()}, and restores the interrupt flag if interrupted.
     *
     * @since 2026-05-21
     */
    public static void shutdownExecutorService() {
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(EXECUTOR_SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                logDroppedAuditTasks(executorService.shutdownNow());
            }
        } catch (InterruptedException e) {
            logDroppedAuditTasks(executorService.shutdownNow());
            Thread.currentThread().interrupt();
        }
    }

    private static void executeAsync(OscarLog oscarLog) {
        try {
            executorService.execute(new AddLogExecutorTask(oscarLog));
        } catch (RejectedExecutionException e) {
            logger.warn("Audit log executor rejected task; persisting synchronously", e);
            addLogSynchronous(oscarLog);
        }
    }

    private static void logDroppedAuditTasks(List<Runnable> droppedTasks) {
        if (droppedTasks.isEmpty()) {
            return;
        }
        StringBuilder taskTypes = new StringBuilder();
        for (Runnable task : droppedTasks) {
            if (taskTypes.length() > 0) {
                taskTypes.append(", ");
            }
            taskTypes.append(task.getClass().getName());
        }
        logger.warn("Audit log executor shutdown dropped {} queued task(s): {}", droppedTasks.size(), taskTypes);
    }

    public static void addLogSynchronous(LoggedInInfo loggedInInfo, String action, String data) {
        addLogSynchronous(buildSimpleEntry(loggedInInfo, action, data));
    }

    /** Writes the same audit fields as the three-argument synchronous overload in its own transaction. */
    public static void addLogSynchronousInNewTransaction(LoggedInInfo loggedInInfo, String action, String data) {
        addLogSynchronousInNewTransaction(buildSimpleEntry(loggedInInfo, action, data));
    }

    private static OscarLog buildSimpleEntry(LoggedInInfo loggedInInfo, String action, String data) {
        OscarLog logEntry = new OscarLog();
        if (loggedInInfo.getLoggedInSecurity() != null)
            logEntry.setSecurityId(loggedInInfo.getLoggedInSecurity().getSecurityNo());
        if (loggedInInfo.getLoggedInProvider() != null) logEntry.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        logEntry.setAction(action);
        logEntry.setData(data);
        return logEntry;
    }

    /**
     * This method will add a log entry asynchronously in a separate thread.
     */
    public static void addLog(String provider_no, String action, String content, String data) {
        addLog(provider_no, action, content, null, null, null, data);
    }

    /**
     * This method will add a log entry asynchronously in a separate thread.
     */
    public static void addLog(String provider_no, String action, String content, String contentId, String ip) {
        addLog(provider_no, action, content, contentId, ip, null, null);
    }

    /**
     * This method will add a log entry asynchronously in a separate thread.
     */
    public static void addLog(String provider_no, String action, String content, String contentId, String ip, String demographicNo) {
        addLog(provider_no, action, content, contentId, ip, demographicNo, null);
    }

    /**
     * Copies {@code demographicNo} onto the audit row when it is a number. A value that does not
     * parse is dropped and only its length is logged: callers have passed free text (a note body)
     * in this slot, and echoing it, as {@code NumberFormatException}'s message does, would write
     * PHI into the application log. The audit row is still written, without a patient.
     */
    private static void setDemographicIdIfNumeric(OscarLog logEntry, String demographicNo) {
        String trimmed = StringUtils.trimToNull(demographicNo);
        if (trimmed == null) {
            return;
        }
        try {
            logEntry.setDemographicId(Integer.parseInt(trimmed));
        } catch (NumberFormatException e) {
            // Deliberately not passing e: its message is the unparsable input.
            logger.error("Audit log demographicNo is not a number (length {}); the audit row is saved without a patient",
                    trimmed.length());
        }
    }

    /**
     * Best-effort audit: queues the entry for asynchronous persistence and never throws. If the
     * executor is saturated it persists synchronously, but a persistence failure is only logged
     * (see {@link #addLogSynchronous(OscarLog)}). Use {@link #addLogStrict} where serving data
     * must depend on the audit record having been written.
     */
    public static void addLog(LoggedInInfo loggedInInfo, String action, String content, String contentId, String demographicNo, String data) {
        executeAsync(buildEntry(loggedInInfo, action, content, contentId, demographicNo, data));
    }

    /**
     * Best-effort audit written in the calling thread: for a row that must exist before the caller
     * goes on, such as the audit of a removal written before the record it names is gone. It
     * carries the same columns as the asynchronous
     * {@link #addLog(LoggedInInfo, String, String, String, String, String)} (provider, security
     * id, client address, patient). Never throws; a persistence failure is logged
     * (see {@link #addLogSynchronous(OscarLog)}).
     *
     * @since 2026-11-12
     */
    public static void addLogSynchronous(LoggedInInfo loggedInInfo, String action, String content, String contentId,
            String demographicNo, String data) {
        addLogSynchronous(buildEntry(loggedInInfo, action, content, contentId, demographicNo, data));
    }

    /**
     * Strict audit: persists the entry in the calling thread (joining the caller's transaction
     * if there is one) and lets any persistence failure propagate. Unlike the best-effort
     * {@code addLog}/{@code addLogSynchronous} methods, a caller can rely on a normal return
     * meaning the record was handed to the DAO without error, and can refuse to disclose the
     * audited data when it throws.
     *
     * @throws RuntimeException any failure from {@code OscarLogDao.persist}
     * @since 2026-10-01
     */
    public static void addLogStrict(LoggedInInfo loggedInInfo, String action, String content, String contentId,
            String demographicNo, String data) {
        getOscarLogDao().persist(buildEntry(loggedInInfo, action, content, contentId, demographicNo, data));
    }

    /**
     * Returns after the required audit commits independently of the clinical read transaction.
     * @param caller authenticated user
     * @param action audited operation
     * @param content chart data category
     * @param contentId record identifier
     * @param demographicNo patient identifier
     * @param data optional audit detail
     * @throws IllegalStateException when the entry cannot identify its actor
     * @throws org.springframework.dao.DataAccessException when persistence fails
     * @since 2026-12-11
     */
    public static void addLogStrictInNewTransaction(LoggedInInfo caller, String action, String content,
            String contentId, String demographicNo, String data) {
        getOscarLogDao().persistInNewTransaction(buildEntry(caller, action, content, contentId, demographicNo, data));
    }

    /**
     * Builds an attributed entry for {@link #addLogsSynchronous(List)} without persisting it.
     * Use the same actor and patient columns for list results as for a single record.
     *
     * @throws IllegalStateException when there is no signed-in user to record the entry for, as
     *         when a caller asks the session for its user after the session has ended. The entry
     *         is not written: a row that names nobody answers no audit question.
     */
    public static OscarLog buildEntry(LoggedInInfo loggedInInfo, String action, String content, String contentId,
            String demographicNo, String data) {
        if (loggedInInfo == null) {
            throw new IllegalStateException("An audit entry needs the signed-in user it is recorded for");
        }
        OscarLog entry = buildEntry(loggedInInfo.getLoggedInProvider() == null ? null : loggedInInfo.getLoggedInProviderNo(),
                action, content, contentId, loggedInInfo.getIp(), demographicNo, data);
        if (loggedInInfo.getLoggedInSecurity() != null) entry.setSecurityId(loggedInInfo.getLoggedInSecurity().getSecurityNo());
        return entry;
    }

    private static OscarLog buildEntry(String providerNo, String action, String content, String contentId,
            String ip, String demographicNo, String data) {
        return buildEntry(new OscarLog(), providerNo, action, content, contentId, ip, demographicNo, data);
    }

    private static OscarLog buildEntry(OscarLog entry, String providerNo, String action, String content, String contentId,
            String ip, String demographicNo, String data) {
        entry.setProviderNo(providerNo);
        entry.setAction(action);
        entry.setContent(content);
        entry.setContentId(contentId);
        entry.setIp(ip);
        setDemographicIdIfNumeric(entry, demographicNo);
        entry.setData(data);
        return entry;
    }

    /**
     * This method will add a log entry asynchronously in a separate thread.
     */
    public static void addLog(String provider_no, String action, String content, String contentId, String ip, String demographicNo, String data) {
        executeAsync(buildEntry(provider_no, action, content, contentId, ip, demographicNo, data));
    }

    /** Authoritative audit in the caller's transaction; a failed write must abort the clinical save. */
    public static void addLogStrict(String providerNo, String action, String content, String contentId,
            String ip, String demographicNo, String data) {
        getOscarLogDao().persist(buildEntry(providerNo, action, content, contentId, ip, demographicNo, data));
    }

    /** Persists a queued event in the caller's transaction with the original occurrence time. */
    public static void addLogStrict(String providerNo, String action, String content, String contentId,
            String ip, String demographicNo, String data, java.time.Instant occurred, Integer securityId) {
        var entry = buildEntry(new OscarLog(occurred), providerNo, action, content, contentId, ip, demographicNo, data);
        entry.setSecurityId(securityId);
        getOscarLogDao().persist(entry);
    }

    /**
     * This method will add a log entry in the same thread and can participate in the same transaction if one exists.
     */
    public static void addLogSynchronous(String provider_no, String action, String content, String contentId, String ip) {
        OscarLog oscarLog = new OscarLog();

        oscarLog.setProviderNo(provider_no);
        oscarLog.setAction(action);
        oscarLog.setContent(content);
        oscarLog.setContentId(contentId);
        oscarLog.setIp(ip);

        addLogSynchronous(oscarLog);
    }

    /**
     * This method will add the log entry in the same thread and transaction as it's being called in. This method will not throw exceptions, it will log to the file / console / log4j logger if an error occurs.
     *
     * <p>The one exception is a caller whose transaction is read-only. That transaction cannot hold
     * the row: MariaDB refuses the insert (error 1792), and although the refusal is swallowed here it
     * has already marked the caller's transaction rollback-only, so the caller's own read then fails
     * when it completes. That is how one billed patient with no MRP stopped the whole OHIP claim
     * file (#6995): the read-only file build reads the patient's health care team, which is audited
     * through this method. For such a caller the row is written in a transaction of its own, as
     * {@link #addLogSynchronousInNewTransaction(OscarLog)} writes it.</p>
     */
    public static void addLogSynchronous(OscarLog oscarLog) {
        try {
            if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                getOscarLogDao().persistInNewTransaction(oscarLog);
            } else {
                getOscarLogDao().persist(oscarLog);
            }
        } catch (Exception e) {
            logEntryFailure(oscarLog, e);
        }
    }

    private static void logEntryFailure(OscarLog entry, Exception failure) {
        // The entry and database error messages can both carry note text and patient identifiers.
        logger.error("Audit entry not persisted: action={} {}", entry == null ? null : LogSafe.sanitize(entry.getAction()),
                LogSafe.exceptionTrace(failure));
    }

    /**
     * Best-effort synchronous batch variant of
     * {@link #addLogSynchronous(LoggedInInfo, String, String)} for page/list audit loops.
     *
     * <p>Search callers can request arbitrarily large pages. Build and persist entries in
     * bounded batches, each in a {@code REQUIRES_NEW} transaction for read-only callers.
     * As with {@link #addLogsSynchronous(List)},
     * audit entries for a write transaction commit or roll back with that transaction.</p>
     *
     * @param loggedInInfo LoggedInInfo the authenticated user
     * @param action String the audited action name
     * @param dataList List&lt;String&gt; per-row audit data payloads
     * @since 2026-12-25
     */
    public static void addLogsSynchronous(LoggedInInfo loggedInInfo, String action, List<String> dataList) {
        if (dataList == null || dataList.isEmpty()) {
            return;
        }
        if (dataList.size() == 1) {
            addLogSynchronous(loggedInInfo, action, dataList.get(0));
            return;
        }
        List<OscarLog> entries = new java.util.ArrayList<>(Math.min(dataList.size(), MAX_AUDIT_BATCH_SIZE));
        for (String data : dataList) {
            entries.add(buildSimpleEntry(loggedInInfo, action, data));
            if (entries.size() == MAX_AUDIT_BATCH_SIZE) {
                addLogsSynchronous(entries);
                entries = new java.util.ArrayList<>();
            }
        }
        addLogsSynchronous(entries);
    }

    /**
     * Best-effort synchronous batch variant of {@link #addLogSynchronous(OscarLog)}.
     *
     * <p>Uses a single {@code REQUIRES_NEW} transaction when the caller's transaction is read-only
     * (preserving #6995 safety while avoiding N connection checkouts and commit fsyncs). A batch
     * that owns its transaction retries failed inserts one row at a time only when commit has
     * not been attempted. A batch that participates
     * in a clinical write must never commit those rows independently of the caller.</p>
     *
     * @param oscarLogs List&lt;OscarLog&gt; the audit entries to persist
     * @since 2026-12-25
     */
    public static void addLogsSynchronous(List<OscarLog> oscarLogs) {
        if (oscarLogs == null || oscarLogs.isEmpty()) {
            return;
        }
        if (oscarLogs.stream().anyMatch(Objects::isNull)) {
            var valid = oscarLogs.stream().filter(Objects::nonNull).toList();
            logger.error("Skipped {} null audit entries", oscarLogs.size() - valid.size());
            if (valid.isEmpty()) {
                return;
            }
            oscarLogs = valid;
        }
        if (oscarLogs.size() == 1) {
            addLogSynchronous(oscarLogs.get(0));
            return;
        }
        boolean readOnly = TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        boolean joinsWrite = !readOnly && TransactionSynchronizationManager.isActualTransactionActive();
        try {
            persistAuditBatch(oscarLogs, readOnly, joinsWrite);
        } catch (Exception e) {
            if (joinsWrite) {
                // The failed insert can mark the caller rollback-only. Retrying in a new transaction
                // would record clinical changes even when the entire save rolls back.
                logger.error("Batch audit log persist failed in caller's transaction ({} entries) {}",
                        oscarLogs.size(), LogSafe.exceptionTrace(e));
                return;
            }
            if (!(e instanceof OscarLogDao.BatchInsertException)) {
                // A lost commit acknowledgement or an afterCommit failure can leave durable rows.
                logger.error("Audit batch outcome unknown ({} entries), skipping replay to avoid duplicates {}",
                        oscarLogs.size(), LogSafe.exceptionTrace(e));
                return;
            }
            logger.error("Batch audit log persist failed ({} entries), falling back to per-row persistence {}",
                    oscarLogs.size(), LogSafe.exceptionTrace(e));
            for (OscarLog entry : oscarLogs) {
                addLogSynchronousInNewTransaction(copyAsTransient(entry));
            }
        }
    }

    private static void persistAuditBatch(List<OscarLog> entries, boolean readOnly, boolean joinsWrite) {
        OscarLogDao dao = getOscarLogDao();
        try {
            insertBatch(dao, entries, readOnly);
        } catch (CannotCreateTransactionException failure) {
            // Bound the cost of a temporarily exhausted pool to one retry. A nested
            // operation after commit can also fail to start, but IDENTITY inserts
            // would already have assigned IDs in that case.
            if (joinsWrite || entries.stream().anyMatch(entry -> entry.getId() != null)) {
                throw failure;
            }
            logger.warn("Could not start audit transaction for {} entries, retrying once {}",
                    entries.size(), LogSafe.exceptionTrace(failure));
            insertBatch(dao, entries, readOnly);
        }
    }

    private static void insertBatch(OscarLogDao dao, List<OscarLog> entries, boolean readOnly) {
        if (readOnly) {
            dao.persistBatchInNewTransaction(entries);
        } else {
            dao.persistBatch(entries);
        }
    }

    /**
     * Clones an {@link OscarLog} without its generated {@code id} so entries that received an
     * {@code IDENTITY} key before a rolled-back batch failure can be persisted individually.
     */
    private static OscarLog copyAsTransient(OscarLog source) {
        OscarLog copy = source.getCreated() != null
                ? new OscarLog(source.getCreated().toInstant())
                : new OscarLog();
        copy.setProviderNo(source.getProviderNo());
        copy.setAction(source.getAction());
        copy.setContent(source.getContent());
        copy.setContentId(source.getContentId());
        copy.setIp(source.getIp());
        copy.setDemographicId(source.getDemographicId());
        copy.setData(source.getData());
        copy.setSecurityId(source.getSecurityId());
        return copy;
    }


    /**
     * Adds the log entry in the calling thread but in a transaction of its own, so it neither joins
     * nor depends on a transaction the caller has open: the entry is kept when the caller's
     * transaction rolls back, and it is never written on a caller's read-only connection. Like
     * {@link #addLogSynchronous(OscarLog)} this method does not throw; a failure is logged and does
     * not affect the caller's transaction.
     *
     * @since 2026-11-12
     */
    public static void addLogSynchronousInNewTransaction(OscarLog oscarLog) {
        try {
            getOscarLogDao().persistInNewTransaction(oscarLog);
        } catch (Exception e) {
            logEntryFailure(oscarLog, e);
        }
    }

    /**
     * {@link #addLogSynchronousInNewTransaction(OscarLog)} for a row of the signed-in user: the
     * same columns as {@link #addLog(LoggedInInfo, String, String, String, String, String)}
     * (provider, security id, client address, patient), written in the calling thread in a
     * transaction of its own. The row exists when this returns, survives a rollback of whatever the
     * caller has open, and is never written on the caller's connection. Never throws a persistence
     * failure; it is logged.
     *
     * @since 2026-11-13
     */
    public static void addLogSynchronousInNewTransaction(LoggedInInfo loggedInInfo, String action, String content,
            String contentId, String demographicNo, String data) {
        addLogSynchronousInNewTransaction(buildEntry(loggedInInfo, action, content, contentId, demographicNo, data));
    }


    /**
     * ported from the old caisi pmm_log
     */
    public static void log(String accessType, String entity, String entityId, HttpServletRequest request) {
        OscarLog log = new OscarLog();

        Provider provider = (Provider) request.getSession().getAttribute("provider");
        if (provider != null) log.setProviderNo(provider.getProviderNo());

        log.setAction(accessType);
        log.setContent(entity);
        log.setContentId(entityId);
        log.setIp(request.getRemoteAddr());

        getOscarLogDao().persist(log);
    }
}
