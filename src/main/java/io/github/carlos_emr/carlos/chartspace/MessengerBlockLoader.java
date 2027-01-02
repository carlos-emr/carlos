/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * The ChartSpace Messenger box (#4349): the messages linked to the patient, newest first, as the
 * legacy box lists them ({@code EctDisplayMsgController}). A row is the subject and date and opens the
 * message. Requires {@code _msg} read, which the messaging manager checks again.
 *
 * @since 2026-12-03
 */
@Service
public class MessengerBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "messenger";

    private final SecurityInfoManager securityInfoManager;
    private final MessagingManager messagingManager;

    @Autowired
    public MessengerBlockLoader(SecurityInfoManager securityInfoManager, MessagingManager messagingManager) {
        this.securityInfoManager = securityInfoManager;
        this.messagingManager = messagingManager;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_msg", "r", null)) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<MessageTbl> messages = new ArrayList<>(messagingManager.getMessagesLinkedToDemographic(info, demographicNo));
        // Newest first: by date, then time of day.
        messages.sort(Comparator.comparing(MessageTbl::getDate, Comparator.nullsLast(Comparator.<Date>reverseOrder()))
                .thenComparing(MessageTbl::getTime, Comparator.nullsLast(Comparator.<Date>reverseOrder())));
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (MessageTbl message : messages) {
            String subject = message.getSubject() == null ? "" : message.getSubject();
            // The chart's patient goes with the message, as the legacy box sends it: a provider who is
            // neither sender nor recipient may read a message linked to a chart they can open, and
            // ViewMessage checks that link against the patient named here (#6934).
            String path = message.getId() == null ? ""
                    : "/messenger/ViewMessage?from=encounter&boxType=0&messageID=" + message.getId()
                    + "&demographic_no=" + demographicNo;
            rows.add(new RowBlockDto.Row(subject, "", RowBlockDto.isoDay(message.getDate()), subject, path, List.of()));
        }
        return RowBlockDto.of(rows);
    }
}
