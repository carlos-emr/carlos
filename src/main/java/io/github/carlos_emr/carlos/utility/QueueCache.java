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


import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;


public final class QueueCache<K, V> implements AutoCloseable {
    private static Logger logger = MiscUtils.getLogger();
    private static Timer timer = null;
    private static boolean sharedTimerShutdown = false;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
    private final HashMap<K, V>[] data;
    private TimerTask shiftTask;
    private boolean closed;
    private final int maxPoolSize;
    private final QueueCacheValueCloner<V> cloner;

    public QueueCache(int pools, int objectsToCache, long maxTimeToCache, QueueCacheValueCloner<V> cloner) {
        this(pools, objectsToCache, cloner);
        // Timer.schedule requires a strictly positive period; integer division can
        // yield 0 when maxTimeToCache < pools, which would throw IllegalArgumentException.
        long shiftPeriod = Math.max(1L, maxTimeToCache / (long) pools);
        schedulePeriodicPoolShift(shiftPeriod, shiftPeriod);
    }

    /**
     * Schedules periodic pool shifting while tolerating a concurrent webapp
     * shutdown. Scheduling shares the same class monitor as shutdown so timer
     * creation, task registration, and cancellation cannot race during undeploy.
     */
    private void schedulePeriodicPoolShift(long delay, long period) {
        synchronized (QueueCache.class) {
            if (sharedTimerShutdown) {
                return;
            }
            if (timer == null) {
                timer = new Timer(QueueCache.class.getName(), true);
            }
            shiftTask = new ShiftTimerTask();
            timer.schedule(shiftTask, delay, period);
        }
    }

    /**
     * Cancels the shared shift timer during webapp shutdown so Tomcat does not
     * retain the CARLOS webapp class loader through the timer thread. The class
     * monitor makes cancellation and the shutdown state visible to constructors
     * racing with shutdown.
     */
    static void shutdownSharedTimer() {
        synchronized (QueueCache.class) {
            sharedTimerShutdown = true;
            if (timer != null) {
                // Timer.cancel() discards all scheduled tasks and terminates the
                // timer thread; an additional purge() is unnecessary and would
                // only iterate an already-empty queue post-cancel.
                timer.cancel();
                timer = null;
            }
        }
    }

    static boolean isSharedTimerInitialized() {
        synchronized (QueueCache.class) {
            return timer != null;
        }
    }

    static void resetSharedTimerForTesting() {
        synchronized (QueueCache.class) {
            if (timer != null) {
                timer.cancel();
                timer = null;
            }
            sharedTimerShutdown = false;
        }
    }

    public QueueCache(int pools, int objectsToCache, QueueCacheValueCloner<V> cloner) {
        if (pools <= 0) {
            throw new IllegalArgumentException("pools must be greater than 0");
        }
        this.cloner = cloner;
        this.data = new HashMap[pools];
        this.maxPoolSize = Math.max(10, objectsToCache / pools);

        for (int i = 0; i < pools; ++i) {
            this.data[i] = new HashMap((int) ((double) this.maxPoolSize * 1.5D));
        }

    }

    public void put(K key, V value) {
        rwLock.writeLock().lock();
        try {
            if (closed) return;
            V stored = cloner == null ? value : cloner.cloneBean(value);
            removeLocked(key);
            if (data[0].size() >= maxPoolSize) shiftPoolsLocked();
            data[0].put(key, stored);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private void shiftPoolsLocked() {
        if (closed) return;
        System.arraycopy(data, 0, data, 1, data.length - 1);
        data[0] = new HashMap<>(maxPoolSize);
    }

    public int[] getPoolSizes() {
        rwLock.readLock().lock();
        try {
            int[] sizes = new int[data.length];
            for (int i = 0; i < data.length; i++) sizes[i] = data[i].size();
            return sizes;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void remove(K key) {
        rwLock.writeLock().lock();
        try {
            removeLocked(key);
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private void removeLocked(K key) {
        for (Map<K, V> pool : data) pool.remove(key);
    }

    public V get(K key) {
        // A cloner can re-enter remove/put. A read lock cannot be upgraded,
        // so preserve exclusive, reentrant callbacks for caches using a cloner.
        Lock lock = cloner == null ? rwLock.readLock() : rwLock.writeLock();
        lock.lock();
        try {
            for (Map<K, V> pool : data) {
                V result = pool.get(key);
                if (result != null) return cloner == null ? result : cloner.cloneBean(result);
            }
            return null;
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        rwLock.readLock().lock();
        try {
            int count = 0;
            for (Map<K, V> pool : data) count += pool.size();
            return count;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    /** Cancel just this cache's task. The shared timer remains available to other caches. */
    @Override
    public void close() {
        rwLock.writeLock().lock();
        try {
            if (closed) return;
            closed = true;
            for (Map<K, V> pool : data) pool.clear();
            if (shiftTask != null) {
                shiftTask.cancel();
                synchronized (QueueCache.class) {
                    if (timer != null) timer.purge();
                }
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private class ShiftTimerTask extends TimerTask {
        private ShiftTimerTask() {
        }

        public void run() {
            rwLock.writeLock().lock();
            try {
                shiftPoolsLocked();
            } catch (RuntimeException e) {
                logger.error("Error rotating cache pools", e);
            } finally {
                rwLock.writeLock().unlock();
            }

        }
    }
}
