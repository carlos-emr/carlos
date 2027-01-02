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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Puts the user into the session in the form that the pages of the messenger read. The compose page, the page after sending
 * and the windows of the attachments send the browser to the sign-in page if the session lacks it.
 */
@Component
public class MsgSessionBeanResolver {

    private static final String ATTRIBUTE = "msgSessionBean";

    private final ProviderManager2 providers;

    public MsgSessionBeanResolver(ProviderManager2 providers) {
        this.providers = providers;
    }

    /**
     * The bean of this user, a new one if the session has none or that of somebody else.
     *
     * @throws SecurityException if the user has no provider record
     */
    public MsgSessionBean resolve(HttpSession session, LoggedInInfo user) {
        String providerNo = user.getLoggedInProviderNo();
        if (session.getAttribute(ATTRIBUTE) instanceof MsgSessionBean bean && providerNo.equals(bean.getProviderNo())) {
            return bean;
        }
        Provider provider = providers.getProvider(user, providerNo);
        if (provider == null) {
            throw new SecurityException("Unable to initialize messaging session: provider record not found");
        }
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo(providerNo);
        bean.setUserName(provider.getFirstName() + " " + provider.getLastName());
        session.setAttribute(ATTRIBUTE, bean); // nosemgrep: tainted-session-from-http-request -- number from the sign-in, name from the database
        return bean;
    }
}
