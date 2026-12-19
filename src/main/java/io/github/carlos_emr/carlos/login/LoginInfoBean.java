/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 */

package io.github.carlos_emr.carlos.login;

import java.util.Calendar;
import java.util.GregorianCalendar;

/**
 * Class LoginInfoBean : set login status when bWAN = true 2003-01-29
 */
public final class LoginInfoBean {
    private GregorianCalendar starttime = null;
    private int times = 1;
    private int pending = 0;
    private int status = 1; // 1 - normal, 0 - block out

    private int maxtimes = 3;
    private int maxduration = 10;

    public LoginInfoBean() {
    }

    public LoginInfoBean(GregorianCalendar starttime1, int maxtimes1, int maxduration1) {
        starttime = starttime1;
        maxtimes = maxtimes1 - 1;
        maxduration = maxduration1;
        if (times > maxtimes) {
            status = 0; // 1 - normal, 0 - block out
        }
    }

    /**
     * Creates a tracking entry with zero committed failures and one in-flight attempt reserved,
     * used when reserving an attempt slot atomically before password verification executes.
     *
     * @param starttime1 GregorianCalendar start of the tracking window
     * @param maxtimes1 int configured {@code login_max_failed_times}
     * @param maxduration1 int configured {@code login_max_duration} in minutes
     * @return LoginInfoBean entry holding one reserved pending attempt
     */
    static LoginInfoBean forPendingReservation(GregorianCalendar starttime1, int maxtimes1, int maxduration1) {
        LoginInfoBean bean = new LoginInfoBean();
        bean.starttime = starttime1;
        bean.times = 0;
        bean.pending = 1;
        bean.status = 1;
        bean.maxtimes = maxtimes1 - 1;
        bean.maxduration = maxduration1;
        return bean;
    }

    /**
     * Starts a fresh failed-login tracking window: clears the failed-attempt counter and
     * releases any lockout.
     *
     * <p>Historically the two assignments below declared locals that shadowed the instance
     * fields, so the reset silently did nothing and a username entry could stay locked out
     * (or keep a stale attempt count) forever. The window counter is left at zero here; the
     * caller is responsible for recording the attempt that triggered the reset.
     *
     * @param starttime1 start time of the new tracking window
     */
    public void initialLoginInfoBean(GregorianCalendar starttime1) {
        starttime = starttime1;
        times = 0;
        status = 1; // 1 - normal, 0 - block out
    }

    /**
     * Records a failed login attempt and blocks the entry once the configured threshold is
     * exceeded.
     *
     * <p>When the previous tracking window has expired the entry is reset first and this
     * failure is counted as the first attempt of the new window, matching what a brand-new
     * entry created through {@link #LoginInfoBean(GregorianCalendar, int, int)} records for
     * a first failure. Dropping it instead would grant one extra attempt per window.
     *
     * @param now current time, also the start of a new window when the old one has expired
     * @param times1 legacy parameter, ignored; the internal counter is incremented by one
     */
    public void updateLoginInfoBean(GregorianCalendar now, int times1) {
        //if time out, initial bean again.
        if (getTimeOutStatus(now)) {
            initialLoginInfoBean(now);
        }
        //else times++. if times out, status block
        ++times;
        if (times > maxtimes)
            status = 0; // 1 - normal, 0 - block out
    }

    public boolean getTimeOutStatus(GregorianCalendar now) {
        boolean btemp = false;
        //if time out and status is 1, return true
        GregorianCalendar cal = (GregorianCalendar) starttime.clone();
        cal.add(Calendar.MINUTE, maxduration);
        if (cal.getTimeInMillis() < now.getTimeInMillis())
            btemp = true; //starttime = starttime1;

        return btemp;
    }

    public void setStarttime(GregorianCalendar starttime1) {
        starttime = starttime1;
    }

    public void setTimes(int times1) {
        times = times1;
    }

    public void setStatus(int status1) {
        status = status1;
    }

    public GregorianCalendar getStarttime() {
        return (starttime);
    }

    public int getTimes() {
        return (times);
    }

    public int getStatus() {
        return (status);
    }

    /**
     * Reports whether this entry is currently blocked, either because committed failures already
     * tripped the lockout or because committed plus in-flight attempts fill the configured budget.
     *
     * @return boolean {@code true} when no further concurrent attempt may start
     */
    boolean isBlocked() {
        return status == 0 || (times + pending) > maxtimes;
    }

    /**
     * Reports whether only attempts still in flight keep this entry at its limit: no committed
     * failure has locked it, and settling one in-flight attempt either frees a slot (it
     * succeeded) or decides the lockout (it failed).
     *
     * <p>A caller refused in this state has not been locked out. Correct sign-ins arriving
     * together from one address (staff behind one NAT address at opening time) reach it as soon
     * as more of them overlap than {@code login_max_failed_times} allows in flight.</p>
     *
     * @return boolean {@code true} when the entry is full only because of in-flight attempts
     */
    boolean isHeldOnlyByPendingAttempts() {
        return status == 1 && times <= maxtimes && pending > 0;
    }

    /**
     * Reserves one in-flight attempt slot if the budget permits. Must be invoked while holding
     * the shared {@link LoginList} monitor.
     *
     * @param now GregorianCalendar current timestamp
     * @param maxtimes1 int configured {@code login_max_failed_times}
     * @param maxduration1 int configured {@code login_max_duration} in minutes
     * @return boolean {@code true} if a slot was reserved; {@code false} if blocked
     */
    boolean tryReservePending(GregorianCalendar now, int maxtimes1, int maxduration1) {
        if (pending == 0 && getTimeOutStatus(now)) {
            initialLoginInfoBean(now);
            maxtimes = maxtimes1 - 1;
            maxduration = maxduration1;
        }
        if (isBlocked()) {
            return false;
        }
        pending++;
        return true;
    }

    /**
     * Converts a previously reserved in-flight slot into a committed failed attempt and trips
     * lockout once {@code times > maxtimes}. Must be invoked under the {@link LoginList} monitor.
     *
     * @param now GregorianCalendar current timestamp
     */
    void commitPendingFailure(GregorianCalendar now) {
        if (pending > 0) {
            pending--;
        }
        if (getTimeOutStatus(now)) {
            initialLoginInfoBean(now);
        }
        ++times;
        if (times > maxtimes) {
            status = 0; // 1 - normal, 0 - block out
        }
    }

    /**
     * Releases a previously reserved in-flight slot after authentication succeeded or completed
     * without counting as a failure. Must be invoked under the {@link LoginList} monitor.
     */
    void releasePending() {
        if (pending > 0) {
            pending--;
        }
    }

    int getPending() {
        return pending;
    }

    boolean isEmpty() {
        return times <= 0 && pending <= 0;
    }
}
