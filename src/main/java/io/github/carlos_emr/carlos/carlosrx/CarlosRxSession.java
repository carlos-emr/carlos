/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;

import java.util.Collections;
import java.util.Enumeration;
import java.util.Set;

/**
 * A view of the authenticated session for shared clinical handlers and JSPs. Only transient
 * prescribing state is private to this module. In particular, login, CSRF and the session
 * mutex remain on the real session and sign-out discards both workspaces.
 */
record CarlosRxSession(HttpSession delegate) implements HttpSession {
    private static final String PREFIX = "carlosrx.workspace.";
    private static final Set<String> PRIVATE = Set.of(RxSessionBeanResolver.BEANS_ATTRIBUTE,
            "rxReprintByPatient", "rx.allergySaveTokens", "profileViewSpec", "RX_ADDR", "hideResources", "rxPageSize");

    private static String key(String name) {
        return PRIVATE.contains(name) ? PREFIX + name : name;
    }

    @Override public Object getAttribute(String name) { return delegate.getAttribute(key(name)); }
    @Override public void setAttribute(String name, Object value) { delegate.setAttribute(key(name), value); }
    @Override public void removeAttribute(String name) { delegate.removeAttribute(key(name)); }

    @Override
    public Enumeration<String> getAttributeNames() {
        return Collections.enumeration(Collections.list(delegate.getAttributeNames()).stream()
                .filter(name -> !PRIVATE.contains(name))
                .map(name -> name.startsWith(PREFIX) ? name.substring(PREFIX.length()) : name)
                .toList());
    }

    @Override public long getCreationTime() { return delegate.getCreationTime(); }
    @Override public String getId() { return delegate.getId(); }
    @Override public long getLastAccessedTime() { return delegate.getLastAccessedTime(); }
    @Override public ServletContext getServletContext() { return delegate.getServletContext(); }
    @Override public void setMaxInactiveInterval(int seconds) { delegate.setMaxInactiveInterval(seconds); }
    @Override public int getMaxInactiveInterval() { return delegate.getMaxInactiveInterval(); }
    @Override public void invalidate() { delegate.invalidate(); }
    @Override public boolean isNew() { return delegate.isNew(); }
}
