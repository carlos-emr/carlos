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
package io.github.carlos_emr.carlos.commn.jobs;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.OscarJobDao;
import io.github.carlos_emr.carlos.commn.model.OscarJob;
import io.github.carlos_emr.carlos.commn.model.OscarJobType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ReflectionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronTrigger;

public class OscarJobUtils {

    /**
     * Allowed package prefix for job class instantiation via reflection.
     *
     * <p>Only classes whose fully-qualified name begins with this prefix may be loaded
     * by {@link #isJobTypeCurrentlyValid(OscarJobType)} and {@link #scheduleJob(OscarJob)}.
     * Job class names are stored in the database and this prevents a compromised row
     * from loading arbitrary JVM classes (CWE-470).</p>
     *
     * @see ReflectionConstants#CARLOS_PACKAGE_PREFIX
     */
    private static final String ALLOWED_JOB_PACKAGE_PREFIX = ReflectionConstants.CARLOS_PACKAGE_PREFIX;

    public static boolean isJobTypeCurrentlyValid(OscarJobType oscarJobType) {

        if (oscarJobType == null || oscarJobType.getClassName() == null) {
            return false;
        }

        String className = oscarJobType.getClassName().trim();
        if (!className.startsWith(ALLOWED_JOB_PACKAGE_PREFIX)) {
            MiscUtils.getLogger().warn("Rejected job class outside allowed package: {}",
                    LogSafe.sanitize(className));
            return false;
        }

        try {
            Class<?> clazz = jobClass(className);
            return OscarRunnable.class.isAssignableFrom(clazz) && !java.lang.reflect.Modifier.isAbstract(clazz.getModifiers());
        } catch (ClassNotFoundException | LinkageError | SecurityException unavailable) {
            return false;
        }
    }

    private static Class<?> jobClass(String name) throws ClassNotFoundException {
        if (!name.startsWith(ALLOWED_JOB_PACKAGE_PREFIX)) throw new SecurityException("Unsupported job package");
        return Class.forName(name, false, OscarRunnable.class.getClassLoader()); // nosemgrep: unsafe-reflection -- package checked above
    }

    // A replacement cron can fire while its cancelled predecessor is still executing.
    // Defer that tick as the single worker did, without delaying other job IDs.
    private static final ConcurrentHashMap<Integer, CountDownLatch> RUNNING_JOBS = new ConcurrentHashMap<>();

    static final class ScheduledInvocation implements Runnable {
        private final int jobId;
        private final Runnable invocation;
        volatile ScheduledFuture<?> timer;

        ScheduledInvocation(int jobId, Runnable job) {
            this.jobId = jobId;
            this.invocation = withDatabaseCleanup(job);
        }

        private boolean cancelled() {
            // The first tick can start before schedule() returns its future.
            return timer != null && timer.isCancelled();
        }

        @Override
        public void run() {
            CountDownLatch done = new CountDownLatch(1);
            CountDownLatch previous;
            while ((previous = RUNNING_JOBS.putIfAbsent(jobId, done)) != null) {
                try {
                    // An edit calls cancel(false), so a stale waiter gets no interrupt.
                    // Release its worker even if the predecessor is still running.
                    if (!previous.await(1, TimeUnit.SECONDS) && cancelled()) {
                        return;
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            try {
                // A further edit may have cancelled this timer while we were waiting.
                if (!cancelled()) {
                    invocation.run();
                }
            } finally {
                RUNNING_JOBS.remove(jobId, done);
                done.countDown();
            }
        }
    }

    static Runnable withDatabaseCleanup(Runnable job) {
        return () -> {
            try {
                job.run();
            } finally {
                io.github.carlos_emr.carlos.utility.DbConnectionFilter.releaseAllThreadDbResources();
            }
        };
    }

    public static void initializeJobExecutionFramework() throws Exception {
        //SpringTaskScheduler
        OscarJobDao oscarJobDao = SpringUtils.getBean(OscarJobDao.class);


        for (OscarJob job : oscarJobDao.findAll(0, OscarJobDao.MAX_LIST_RETURN_SIZE)) {
            scheduleJob(job);
        }

    }

    public static void resetJobExecutionFramework() throws Exception {
        //SpringTaskScheduler
        OscarJobDao oscarJobDao = SpringUtils.getBean(OscarJobDao.class);


        for (Integer jobId : OscarJobExecutingManager.getFutures().keySet()) {
            cancelJob(jobId, false);
        }


        for (OscarJob job : oscarJobDao.findAll(0, OscarJobDao.MAX_LIST_RETURN_SIZE)) {
            scheduleJob(job);
        }

    }


    public static boolean scheduleJob(OscarJob job) {
        synchronized (OscarJobExecutingManager.schedulingLock(job.getId())) {
            try {
                // Keep cancellation, registration and publication together for this job ID.
                return OscarJobExecutingManager.getFutures().compute(job.getId(), (id, current) -> {
                    cancelFuture(current, false);
                    return registerJob(job);
                }) != null;
            } finally {
                OscarJobExecutingManager.purgeCompletedFutures();
            }
        }
    }

    public static void cancelJob(Integer jobId, boolean interrupt) {
        synchronized (OscarJobExecutingManager.schedulingLock(jobId)) {
            OscarJobExecutingManager.getFutures().computeIfPresent(jobId, (id, current) -> {
                cancelFuture(current, interrupt);
                return null;
            });
        }
    }

    private static void cancelFuture(ScheduledFuture<?> future, boolean interrupt) {
        if (future != null && !future.cancel(interrupt) && !future.isDone()) {
            throw new IllegalStateException("The scheduled job could not be cancelled");
        }
    }

    @SuppressWarnings("unchecked")
    private static ScheduledFuture<Object> registerJob(OscarJob job) {
        if (!job.isEnabled()) {
            return null;
        }
        if (job.getCronExpression() == null) {
            return null;
        }
        if (job.getOscarJobType() == null || !job.getOscarJobType().isEnabled() || !OscarJobUtils.isJobTypeCurrentlyValid(job.getOscarJobType())) {
            return null;
        }

        CronTrigger trigger = new CronTrigger(job.getCronExpression());

        String jobClassName = job.getOscarJobType().getClassName().trim();
        if (!jobClassName.startsWith(ALLOWED_JOB_PACKAGE_PREFIX)) {
            throw new SecurityException("Job class outside allowed package: "
                    + LogSafe.sanitize(jobClassName));
        }
        OscarRunnable oscarRunnableInstance;
        try {
            oscarRunnableInstance = jobClass(jobClassName)
                    .asSubclass(OscarRunnable.class)
                    .getDeclaredConstructor()
                    .newInstance();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("The scheduled job could not be created", failure);
        }

        Security security = new Security();
        security.setSecurityNo(0);
        oscarRunnableInstance.setLoggedInSecurity(security);

        Provider provider = SpringUtils.getBean(ProviderDao.class).getProvider(job.getProviderNo());
        if (provider == null) {
            return null;
        }
        oscarRunnableInstance.setLoggedInProvider(provider);
        oscarRunnableInstance.setConfig(job.getConfig());

        TaskScheduler taskScheduler = SpringUtils.getBean(TaskScheduler.class);
        ScheduledInvocation invocation = new ScheduledInvocation(job.getId(), oscarRunnableInstance);
        ScheduledFuture<Object> timer = (ScheduledFuture<Object>) taskScheduler.schedule(invocation, trigger);
        invocation.timer = timer;
        return timer;
    }

}
