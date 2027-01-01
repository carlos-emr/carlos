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


package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.util.OptionalInt;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;

/**
 * @author jay
 */
public class TeleplanService {
    static Logger log = MiscUtils.getLogger();

    private final TeleplanResponseLogDao responseLogDao;

    /**
     * Creates a new instance of TeleplanService backed by the supplied response log DAO.
     *
     * @param responseLogDao TeleplanResponseLogDao used to record Teleplan broker replies
     */
    public TeleplanService(TeleplanResponseLogDao responseLogDao) {
        this.responseLogDao = responseLogDao;
    }


    public TeleplanAPI getTeleplanAPI(String username, String password) throws TeleplanLogOnException {
        return loggedIn(new TeleplanAPI(responseLogDao), username, password);
    }

    /**
     * As {@link #getTeleplanAPI}, for sending a claim file: each request of the returned client, its log on included,
     * is cancelled once {@link TeleplanAPI#SEND_EXCHANGE_DEADLINE} has passed, so the upload cannot still be running
     * when its record is taken as over and Send again is offered.
     */
    public TeleplanAPI getTeleplanAPIForSend(String username, String password) throws TeleplanLogOnException {
        return loggedIn(new TeleplanAPI(TeleplanAPI.SEND_EXCHANGE_DEADLINE, responseLogDao), username, password);
    }

    private static TeleplanAPI loggedIn(TeleplanAPI tAPI, String username, String password)
            throws TeleplanLogOnException {
        TeleplanResponse tr = tAPI.login(username, password);

        if (tr != null && "SUCCESS".equals(tr.getResult())) {
            return tAPI;
        }
        // No reply with a result (the request failed, was cancelled at its deadline or was redirected; TeleplanAPI
        // answers a reply without a result as none): not logged on.
        if (tr == null) {
            throw new TeleplanLogOnException("Teleplan did not answer the log on");
        }
        throw new TeleplanLogOnException(tr.getResult(), tr.getMsgs());
    }


    public static int findExpectedSequenceNumber(String errormsg) {
        //TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112
        log.debug("WORKING FROM ERROR MSG {}", errormsg);
        int i = errormsg.lastIndexOf("COMMITTED:");
        if (i == -1) {
            throw new IllegalStateException("Unexpected message " + errormsg);
        }
        String numStr = errormsg.substring(i + 10);
        return Integer.parseInt(numStr);
    }


    /**
     * Asks Teleplan for the last sequence number it committed for this data centre. It uploads a one-line file
     * (just the header) carrying the last possible sequence number. If Teleplan accepts it, the next sequence number
     * is 1, so this answers 0 for the caller's increment to roll to 1. Far more likely, Teleplan refuses it and its
     * message names the last committed number, which this answers.
     *
     * @return the sequence number, or empty when Teleplan did not answer the probe: no reply with a result came (the
     *     request failed, or Teleplan redirected it, which is not followed). The caller must then keep the stored
     *     sequence as it is.
     * @throws IllegalStateException when Teleplan answered with a message that names no last committed number
     */
    public OptionalInt getSequenceNumber(TeleplanAPI tAPI, String datacenter) throws IOException {

        String e = "VS1" + datacenter + "9999999V6242OSCAR_MCMASTER           V1.1      20030930OSCAR MCMASTER                          (905) 575-1300                                                                                   ";

        File getSequenceFile = File.createTempFile("oscarseq", "fil");
        TeleplanResponse tr;
        try {
            try (BufferedWriter out = new BufferedWriter(new FileWriter(getSequenceFile))) {
                out.write(e);
            }

            tr = tAPI.putMSPFile(getSequenceFile);
        } finally {
            getSequenceFile.delete();
        }
        if (tr == null) {
            log.warn("Teleplan did not answer the sequence number probe; the stored sequence is kept");
            return OptionalInt.empty();
        }
        log.debug("Reply to the sequence number probe: {}", tr);

        if (tr.isSuccess()) {
            return OptionalInt.of(0);  // what are the chances!
        }
        return OptionalInt.of(findExpectedSequenceNumber(tr.getMsgs()));
    }
}
