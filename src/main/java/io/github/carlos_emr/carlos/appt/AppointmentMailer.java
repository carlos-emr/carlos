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


package io.github.carlos_emr.carlos.appt;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Date;
import java.util.Properties;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;

import io.github.carlos_emr.CarlosProperties;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.utility.DateUtils;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;

import io.github.carlos_emr.carlos.service.MessageMailer;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author mweston4
 */

/*
 * New emailing feature (EmailManager) is in production, utilizing JavaMailSender.
 * This method will be updated to use EmailManager for sending emails in the future.
 *
 * TODO: Update the deprecated code to use the EmailManager once the new emailing feature is fully implemented.
 */
@Deprecated
public class AppointmentMailer implements MessageMailer {

    private static final Logger logger = MiscUtils.getLogger();

    private MailSender mailSender;
    private SimpleMailMessage message;
    private StringBuilder msgTextTemplate;
    private Integer apptNo;
    private Demographic demographic;

    OscarAppointmentDao dao = (OscarAppointmentDao) SpringUtils.getBean(OscarAppointmentDao.class);


    public AppointmentMailer(Integer apptNo, Demographic demographic) {
        this.mailSender = (MailSender) SpringUtils.getBean(MailSender.class);
        this.message = null;
        this.msgTextTemplate = new StringBuilder();
        this.apptNo = apptNo;
        this.demographic = demographic;
    }

    public void setMailSender(MailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void setApptNo(Integer apptNo) {
        this.apptNo = apptNo;
    }

    public void setDemographic(Demographic demographic) {
        this.demographic = demographic;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision; path derived from trusted configuration/constant/DB value, not user-controllable input")
    private void setMessageHeader() {
        if (this.message == null) {
            Properties op = CarlosProperties.getInstance();

            String msgTemplatePath = "";
            Appointment appt = dao.find(this.apptNo);

            if (appt != null) {
                ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);

                Provider apptProvider = providerDao.getProvider(appt.getProviderNo());

                if (apptProvider != null) {
                    String providerTeam = apptProvider.getTeam();

                    if (providerTeam != null && !providerTeam.isEmpty()) {
                        msgTemplatePath = op.getProperty("appt_reminder_template." + providerTeam.toLowerCase());
                    }
                }
            }

            if (msgTemplatePath == null || msgTemplatePath.isEmpty()) {
                msgTemplatePath = op.getProperty("appt_reminder_template");
            }

            if (msgTemplatePath != null) {
                String msgMime = op.getProperty("appt_reminder_mime");

                if ((msgMime == null) || msgMime.equalsIgnoreCase("no")) {
                    this.message = new SimpleMailMessage();
                } else {
                    //TODO
                }


                InputStream fstream = null;
                DataInputStream instream = null;

                try {
                    InternetAddress emailAddress = new InternetAddress(demographic.getEmail(), true);
                    this.message.setTo(emailAddress.toString());


                    fstream = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(msgTemplatePath)));
                    instream = new DataInputStream(fstream);

                    BufferedReader bufreader = new BufferedReader(new InputStreamReader(instream));
                    String strLine;

                    //read in message template and header information
                    int lineIndex = 0;
                    while ((strLine = bufreader.readLine()) != null) {
                        if (lineIndex < 2) {
                            applyTemplateHeader(this.message, strLine);
                        } else {
                            this.msgTextTemplate.append(strLine).append("\n");
                        }
                        lineIndex++;
                    }
                } catch (FileNotFoundException fnf) {
                    logger.error("No Appointment Reminder Template found: {}", LogSafe.exceptionTrace(fnf));
                } catch (IOException io) {
                    logger.error("IOException occurred: {}", LogSafe.exceptionTrace(io));
                } catch (SecurityException se) {
                    logger.error("Invalid appointment reminder template path: {}", LogSafe.exceptionTrace(se));
                } catch (AddressException addr) {
                    logger.error("Invalid appointment reminder recipient address");
                } finally {
                    try {
                        if (instream != null) {
                            instream.close();
                        }

                        if (fstream != null) {
                            fstream.close();
                        }
                    } catch (IOException io) {
                        logger.error("IOException occurred: {}", LogSafe.exceptionTrace(io));
                    }
                }
            }
        }
    }

    /** Parse one template header without losing colons in the value or indexing a missing part. */
    static void applyTemplateHeader(SimpleMailMessage target, String line) {
        int separator = line.indexOf(':');
        String key = separator < 0 ? line : line.substring(0, separator);
        boolean from = io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("From", key);
        boolean subject = io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase("Subject", key);
        if (!from && !subject) return;
        if (separator < 0 || separator == line.length() - 1) {
            throw new IllegalArgumentException("Invalid appointment reminder template header");
        }
        String value = line.substring(separator + 1);
        if (from) target.setFrom(value);
        else target.setSubject(value);
    }

    private void fillMessageText() {

        if ((this.message != null) && (this.msgTextTemplate.length() > 0)) {

            Date today = new Date();

            Appointment a = dao.find(this.apptNo);

            ClinicDAO clinicDao = (ClinicDAO) SpringUtils.getBean(ClinicDAO.class);
            Clinic clinic = clinicDao.getClinic();

            if (a == null) {
                logger.error("Appointment (" + this.apptNo + ") not found for demographic no (" + this.demographic.getDemographicNo() + ") on Date: " + today);
            } else {

                String msgText = msgTextTemplate.toString();
                msgText = msgText.replaceAll("<today>", DateUtils.getDate());
                msgText = msgText.replaceAll("<appointment_date>", a.getAppointmentDate().toString());
                msgText = msgText.replaceAll("<appointment_time>", a.getStartTime().toString());
                msgText = msgText.replaceAll("<first_name>", this.demographic.getFirstName());
                msgText = msgText.replaceAll("<last_name>", this.demographic.getLastName());

                msgText = msgText.replaceAll("<clinic_name>", clinic.getClinicName());
                msgText = msgText.replaceAll("<clinic_addressLine>", clinic.getClinicAddress());
                msgText = msgText.replace("<clinic_phone>", java.util.Objects.toString(clinic.getClinicPhone(), ""));

                msgText = msgText.replaceAll("<appt_reason>", a.getReason());

                this.message.setText(msgText);
            }
        } else {
            logger.error("Cannot populate message text - no message or message template available");
        }
    }

    public void prepareMessage() {
        setMessageHeader();
        fillMessageText();
    }

    @Override
    public void send() throws Exception {
        throw new UnsupportedOperationException("This method is no longer supported.");
        // try {
        //     boolean doSend = false;

        //     if ((mailSender != null) && (this.message != null)) {

        //         if ((this.message.getText() != null) && (this.message.getFrom() != null) && (this.message.getSubject() != null)) {
        //             String[] toAddrs = this.message.getTo();
        //             if (toAddrs.length > 0) {
        //                 boolean toValid = true;
        //                 for (String addr : toAddrs) {
        //                     if (addr.isEmpty()) {
        //                         toValid = false;
        //                     }
        //                 }
        //                 if (toValid) {
        //                     doSend=true;
        //                 }
        //             }        
        //         }
        //     }

        //     if (doSend) {
        //         mailSender.send(this.message);

        //         //Update appt history accordingly      
        //         Appointment appt = daos.find(this.apptNo);
        //         if(appt != null) {
        //         	appt.setRemarks(appt.getRemarks() + "Emailed:" + DateUtils.getCurrentDateOnlyStr("-") +"\n");
        //         	daos.merge(appt);
        //         }
        //     }
        //     else {
        //         logger.error("MailSender is not instantiated or MailMessage is not prepared");
        //     }
        // }
        // catch(Exception e) {
        //     logger.error("An error occurred", e);
        // }
    }
}
