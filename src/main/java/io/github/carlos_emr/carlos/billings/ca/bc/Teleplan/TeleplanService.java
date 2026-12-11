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


package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.util.OptionalInt;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * @author jay
 */
public class TeleplanService {
    static Logger log = MiscUtils.getLogger();

    /**
     * Creates a new instance of TeleplanService
     */
    public TeleplanService() {
    }


    ////////
//     public int findExpectedSequenceNumber(){
//        //TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112
//        String errormsg = "TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112";
//        int i = errormsg.lastIndexOf("COMMITTED:");
//        log.debug(i);
//        log.debug(errormsg.substring(i+10));
//        return i;
//    }


    public TeleplanAPI getTeleplanAPI(String username, String password) throws Exception {
        return loggedIn(new TeleplanAPI(), username, password);
    }

    /**
     * As {@link #getTeleplanAPI}, for sending a claim file: each request of the returned client, its log on included,
     * is cancelled once {@link TeleplanAPI#SEND_EXCHANGE_DEADLINE} has passed, so the upload cannot still be running
     * when its record is taken as over and Send again is offered.
     */
    public TeleplanAPI getTeleplanAPIForSend(String username, String password) throws Exception {
        return loggedIn(new TeleplanAPI(TeleplanAPI.SEND_EXCHANGE_DEADLINE), username, password);
    }

    private static TeleplanAPI loggedIn(TeleplanAPI tAPI, String username, String password)
            throws TeleplanLogOnException {
        TeleplanResponse tr = tAPI.login(username, password);

        if (tr != null && "SUCCESS".equals(tr.getResult())) {
            return tAPI;
        }
        //TODO: ALSO RESULT COULD BE   EXPIRED.PASSWORD   need some kind of trigger that will propmt user to change password

        // No reply with a result (the request failed, was cancelled at its deadline or was redirected; TeleplanAPI
        // answers a reply without a result as none): not logged on.
        throw new TeleplanLogOnException(tr == null ? "Teleplan did not answer the log on" : tr.getMsgs());
    }


    //////
    public static int findExpectedSequenceNumber(String errormsg) throws Exception {
        //TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112
        log.debug("WORKING FROM ERROR MSG " + errormsg);
        int i = errormsg.lastIndexOf("COMMITTED:");
        if (i == -1) {
            throw new Exception("Unexpected message " + errormsg);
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
     * @throws Exception when Teleplan answered with a message that names no last committed number
     */
    public OptionalInt getSequenceNumber(TeleplanAPI tAPI, String datacenter) throws Exception {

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
        log.debug(tr.toString());

        if (tr.isSuccess()) {
            return OptionalInt.of(0);  // what are the chances!
        }
        return OptionalInt.of(findExpectedSequenceNumber(tr.getMsgs()));
    }

    //////
//    public String getSequenceNumber(){
//    
//        TeleplanAPI tAPI = new TeleplanAPI(); //
//        TeleplanResponse tr = tAPI.login("ttuv6242","jgprk07");
//        
//        String e = "VS1V62429999999V6242OSCAR_MCMASTER           V1.1      20030930OSCAR MCMASTER                          (905) 575-1300                                                                                   ";
//
//        
//        File getSequenceFile =  File.createTempFile("ddd","eee");
//        
//        BufferedWriter out = new BufferedWriter(new FileWriter(getSequenceFile));
//        out.write(e);
//        out.close();
//        
//        tr = tAPI.putAsciiFile(getSequenceFile);
//        getSequenceFile.delete();
//        log.debug(tr.toString());
//        tr = tAPI.logoff();
//        return findExpectedSequenceNumber(tr.toString());
//    }

    public void changePassword(TeleplanAPI tAPI, String oldpassword, String password) {
        //TeleplanAPI tAPI = getTeleplanAPI("ttuv6242","jgprk07");
        TeleplanResponse chgPasswordResp = tAPI.changePassword("ttuv6242", "prkjg07", "jgprk07", "jgprk07");

        log.debug("RESULT " + chgPasswordResp.getResult());
        log.debug(chgPasswordResp.toString());
        tAPI.logoff();
    }
        /*
        tr = tAPI.getLogList();
        log.debug(tr.toString()); 
        
        tr = tAPI.getRemittance(true);
        log.debug(tr.toString());
        
        tr = tAPI.getAsciiFile("9");
        log.debug(tr.toString());
        
        tr = tAPI.checkElig("9151210456","1959","09","17","","","", true, true, true);
        log.debug("CHECKELIG"+tr.toString());
        
        File f = new File("/Users/jay/sandbox/teleplanCommunication/sendMe.txt");
        tr = tAPI.putAsciiFile(f);
        log.debug(tr.toString());
        
         f = new File("/Users/jay/sandbox/teleplanCommunication/sendMe.txt");
        tr = tAPI.putMSPFile(f);
        log.debug(tr.toString());
        */


    //  tr = tAPI.logoff();
    //  log.debug(tr.toString());

    ////////


}
