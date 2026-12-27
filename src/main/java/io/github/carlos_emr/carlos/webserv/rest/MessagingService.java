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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.webserv.rest.conversion.MessagingConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.MessagingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Component("messagingService")
// XML stays first so a request without an explicit Accept keeps the representation the
// XML-only AbstractServiceImpl contract gave legacy callers; JSON is negotiated, not default.
@RequestMapping(value = "/messaging",
        consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
public class MessagingService extends AbstractServiceImpl {

    @Autowired
    private MessagingManager messagingManager;

    private MessagingConverter messagingConverter = new MessagingConverter();


    @GetMapping(value = "/unread", produces = MediaType.APPLICATION_JSON_VALUE)
    public MessagingResponse getMyUnreadMessages(
            @RequestParam(value = "startIndex", defaultValue = "0") int startIndex,
            @RequestParam(value = "limit", defaultValue = "0") int limit) {
        // A negative or oversized page reached the DAO and surfaced as a 500 (#6038).
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiPages.requireValidPage(startIndex, limit);
        Provider provider = getCurrentProvider();
        List<MessageList> msgs = messagingManager.getMyInboxMessages(getLoggedInInfo(), provider.getProviderNo(), MessageList.STATUS_NEW, startIndex, limit);

        MessagingResponse result = new MessagingResponse();
        result.getContent().addAll(messagingConverter.getAllAsTransferObjects(getLoggedInInfo(), msgs));

        if (msgs.size() == limit) {
            result.setTotal(messagingManager.getMyInboxMessagesCount(getLoggedInInfo(), provider.getProviderNo(), MessageList.STATUS_NEW));
        } else {
            result.setTotal(msgs.size());
        }


        return result;
    }


    @GetMapping(value = "/count", produces = MediaType.APPLICATION_JSON_VALUE)
    public int getMyUnreadMessages(
            @RequestParam(value = "demoAttachedOnly", defaultValue = "false") boolean demoAttachedOnly) {
        Provider provider = getCurrentProvider();

        int count = messagingManager.getMyInboxMessageCount(getLoggedInInfo(), provider.getProviderNo(), demoAttachedOnly);

        return count;
    }

    /**
     * Supplies a well-formed XML representation for clients of the legacy XML media type.
     *
     * @param demoAttachedOnly whether to count only messages attached to patients
     * @return the same count as the JSON endpoint, wrapped in an XML count element
     */
    @GetMapping(value = "/count", produces = MediaType.APPLICATION_XML_VALUE)
    public jakarta.xml.bind.JAXBElement<Integer> getUnreadMessageCountXml(
            @RequestParam(value = "demoAttachedOnly", defaultValue = "false") boolean demoAttachedOnly) {
        return new jakarta.xml.bind.JAXBElement<>(new javax.xml.namespace.QName("count"),
                Integer.class, getMyUnreadMessages(demoAttachedOnly));
    }

}
