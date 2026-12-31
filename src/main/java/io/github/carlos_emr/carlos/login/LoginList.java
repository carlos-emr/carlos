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
 *
 */

package io.github.carlos_emr.carlos.login;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import io.github.carlos_emr.carlos.login.LoginCheckLogin.AccountAddressKey;

/**
 * Application-wide lockout entries and their expiry, eviction and address indexes.
 * LoginCheckLogin holds the same private monitor across compound operations, including
 * reservation and settlement. Never expose the backing map or its mutable views.
 */
public final class LoginList {
    static final int MAX_ENTRIES = 10_000;
    static final int MAX_NAMES_PER_ADDRESS = 128;

    private final Object monitor;
    private final Map<Object, LoginInfoBean> entries = new HashMap<>();
    private final Map<String, Integer> namesPerAddress = new HashMap<>();
    private final LinkedHashSet<Object> expiryQueue = new LinkedHashSet<>();
    private final LinkedHashSet<Object> unlocked = new LinkedHashSet<>();
    private final LinkedHashSet<Object> locked = new LinkedHashSet<>();

    LoginList(Object monitor) {
        this.monitor = monitor;
    }

    public static LoginList getLoginListInstance() {
        return LoginCheckLogin.LOCK_LIST;
    }

    // Called under LoginCheckLogin's monitor. Check the requested entry immediately and
    // amortize removal of abandoned names over subsequent requests, even at capacity.
    void expire(Object key, long now) {
        expireOne(key, now);
        for (int i = Math.min(8, expiryQueue.size()); i > 0; i--) {
            Object candidate = expiryQueue.removeFirst();
            if (!expireOne(candidate, now)) {
                expiryQueue.add(candidate);
            }
        }
    }

    private boolean expireOne(Object key, long now) {
        LoginInfoBean bean = entries.get(key);
        if (bean != null && bean.getPending() == 0 && bean.expired(now)) {
            remove(key);
            return true;
        }
        return false;
    }

    boolean admit(Object key, int capacity) {
        if (key instanceof AccountAddressKey account
                && namesPerAddress.getOrDefault(account.address, 0) >= MAX_NAMES_PER_ADDRESS) {
            return false;
        }
        if (entries.size() >= capacity) {
            if (!unlocked.isEmpty()) {
                remove(unlocked.getFirst());
            } else if (!locked.isEmpty()) {
                remove(locked.getFirst());
            } else {
                return false; // every entry is in flight
            }
        }
        return true;
    }

    void index(Object key, LoginInfoBean bean) {
        unlocked.remove(key);
        locked.remove(key);
        if (bean.getPending() == 0) {
            (bean.getStatus() == 0 ? locked : unlocked).add(key);
        }
    }

    LoginInfoBean get(Object key) {
        synchronized (monitor) {
            return entries.get(key);
        }
    }

    void put(Object key, LoginInfoBean value) {
        synchronized (monitor) {
            if (entries.put(key, value) == null) {
                expiryQueue.add(key);
                if (key instanceof AccountAddressKey account) {
                    namesPerAddress.merge(account.address, 1, Integer::sum);
                }
            }
            index(key, value);
        }
    }

    public LoginInfoBean remove(Object key) {
        synchronized (monitor) {
            LoginInfoBean previous = entries.remove(key);
            expiryQueue.remove(key);
            unlocked.remove(key);
            locked.remove(key);
            if (previous != null && key instanceof AccountAddressKey account) {
                namesPerAddress.computeIfPresent(account.address, (address, count) -> count == 1 ? null : count - 1);
            }
            return previous;
        }
    }

    Object[] keys() {
        synchronized (monitor) {
            return entries.keySet().toArray();
        }
    }

    Map<Object, LoginInfoBean> snapshot() {
        synchronized (monitor) {
            return new HashMap<>(entries);
        }
    }

    void clear() {
        synchronized (monitor) {
            entries.clear();
            expiryQueue.clear();
            unlocked.clear();
            locked.clear();
            namesPerAddress.clear();
        }
    }
}
