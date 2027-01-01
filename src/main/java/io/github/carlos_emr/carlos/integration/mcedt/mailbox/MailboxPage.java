/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.Serializable;
import java.math.BigInteger;
import java.util.List;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;
import jakarta.servlet.http.HttpServletRequest;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getTypeList;

/**
 * One page of the list of files that the Ministry keeps for a billing number.
 *
 * @param pages how many pages the whole list has
 * @since 2026-12-29
 */
public record MailboxPage(ResourceFilterForm filter, List<MailboxFile> files, BigInteger pages)
        implements Serializable {

    /** The page that a tab showed last, or an empty one. */
    static MailboxPage shown(HttpServletRequest request, String sessionKey) {
        MailboxPage shown = (MailboxPage) request.getSession().getAttribute(sessionKey);
        return shown == null ? empty(new ResourceFilterForm(null, null, null, null)) : shown;
    }

    /**
     * Asks the Ministry for the page and keeps it for the tab. When the Ministry sends none, the page is empty and a
     * message gives the reason.
     */
    static MailboxPage load(HttpServletRequest request, String sessionKey, ResourceFilterForm filter,
            PageMessages messages, DelegateFactory delegateFactory) {
        MailboxPage page = load(request, filter, messages, delegateFactory);
        request.getSession().setAttribute(sessionKey, page); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
        return page;
    }

    private static MailboxPage load(HttpServletRequest request, ResourceFilterForm filter, PageMessages messages,
            DelegateFactory delegateFactory) {
        try {
            EDTDelegate service = delegateFactory.getEDTDelegateInstance(filter.serviceId());
            Detail list = service.list(filter.resourceType(), filter.status(), BigInteger.valueOf(filter.pageNo()));
            // The filter offers the types beside an empty list as well.
            TypeListResult types = getTypeList(request, service, messages);
            if (list != null && list.getResultSize() != null) {
                return new MailboxPage(filter, list.getData().stream()
                        .map(file -> MailboxFile.of(file, types, filter.serviceId())).toList(), list.getResultSize());
            }
            String refusal = refusal(list);
            if (refusal != null) {
                messages.addError("resourceAction.getResourceList.fault", refusal);
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.getResourceList.fault", e);
        }
        return empty(filter);
    }

    private static MailboxPage empty(ResourceFilterForm filter) {
        return new MailboxPage(filter, List.of(), BigInteger.ZERO);
    }

    /** What the Ministry said instead of sending a list: a refusal comes as the result of the first row. */
    static String refusal(Detail list) {
        if (list == null || list.getData().isEmpty() || list.getData().getFirst().getResult() == null) {
            return null;
        }
        return list.getData().getFirst().getResult().getMsg();
    }
}
