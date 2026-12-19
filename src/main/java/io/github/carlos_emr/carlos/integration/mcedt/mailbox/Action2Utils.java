/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.carlos.utility.LogSafe;

import ca.ontario.health.edt.*;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.CarlosProperties;

import java.io.*;
import java.util.List;
import java.util.*;

import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.*;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Defines utility methods for action classes.
 */
public class Action2Utils {
    private static Logger logger = MiscUtils.getLogger();

/*    static ActionMessages addMessage(String messageId, String... messageParams) {
        ActionMessage message = null;
        if (messageParams != null) {
            message = new ActionMessage(messageId, messageParams);
        } else {
            message = new ActionMessage(messageId);
        }

        ActionMessages messages = new ActionMessages();
        messages.add(ActionMessages.GLOBAL_MESSAGE, message);
        return messages;
    }

    static ActionMessages addMoreMessage(ActionMessages messages, String messageId, String... messageParams) {
        ActionMessage message = null;
        if (messageParams != null) {
            message = new ActionMessage(messageId, messageParams);
        } else {
            message = new ActionMessage(messageId);
        }
        if (messages == null) messages = new ActionMessages();
        messages.add(ActionMessages.GLOBAL_MESSAGE, message);
        return messages;
    }*/

    /*KAI FUNCTIONS*/

    public static List<File> getUploadList() {
        List<File> edtUploadList = new ArrayList<File>();
        CarlosProperties props = CarlosProperties.getInstance();
        String outboxPath = props.getProperty("ONEDT_OUTBOX", "");
        if (outboxPath == null || outboxPath.trim().isEmpty()) {
            logger.warn("ONEDT_OUTBOX is not configured; returning empty upload list");
            return edtUploadList;
        }
        File outbox = PathValidationUtils.resolveConfiguredDirectory(outboxPath, "ONEDT_OUTBOX");
        FileFilter fileFilter = new FileFilter() {
            public boolean accept(File file) {
                return file.isFile() && !file.isHidden();
            }
        };
        File[] toEdt = outbox.listFiles(fileFilter);
        if (toEdt == null) {
            logger.warn("ONEDT_OUTBOX directory is missing or unreadable; returning empty upload list");
            return edtUploadList;
        }
        Arrays.sort(toEdt, Comparator.comparingLong(File::lastModified));
        for (File file : toEdt) {
            edtUploadList.add(file);
        }
        return edtUploadList;
    }

    public static boolean isOHIPFile(String filename) {
        String suffix = filename.substring(filename.lastIndexOf(".") + 1);
        String prefix = filename.substring(0, 2);
        if (suffix.length() == 3 && suffix.matches("\\d+") && prefix.matches("H[A-L]")) {
            return true;
        }
        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isOBECFile(String filename) {
        String suffix = filename.substring(filename.lastIndexOf(".") + 1);
        String prefix = "";
        if (filename.length() < 4) {
            logger.warn("Checked for OBEC file, found one with too short name");
        } else {
            prefix = filename.substring(0, 4);
        }
        return suffix.equalsIgnoreCase("txt") && prefix.equals("OBEC");
    }

    public static void moveOhipToOutBox(Date startDate, Date endDate) {
        try {
            CarlosProperties props = CarlosProperties.getInstance();
            File generatedFiles = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("HOME_DIR", ""), "HOME_DIR");
            File outbox = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
            FileFilter fileFilter = new FileFilter() {
                public boolean accept(File file) {
                    return (file.isFile() && !file.isHidden() && Action2Utils.isOHIPFile(file.getName()));
                }
            };
            File[] toOutbox = generatedFiles.listFiles(fileFilter);
            if (toOutbox != null) {
                Arrays.sort(toOutbox, new Comparator<File>() {
                    public int compare(File f1, File f2) {
                        return Long.valueOf(f1.lastModified()).compareTo(f2.lastModified());
                    }
                });
                for (File file : toOutbox) {
                    if (new Date(file.lastModified()).after(startDate) && new Date(file.lastModified()).before(endDate))
                        copyFileToDirectory(file, outbox, false, true);
                }
            }
//			for (File file : toOutbox) {
//				if (new Date(file.lastModified()).after(startDate) && new Date(file.lastModified()).before(endDate)) copyFileToDirectory(file, outbox,false, true);
//			}
        } catch (Exception e) {
            logger.error("Unable to copy OHIP files to outbox: {}", LogSafe.exceptionTrace(e));
        }
    }

    public static void moveObecToOutBox(Date startDate, Date endDate) {
        try {
            CarlosProperties props = CarlosProperties.getInstance();
            File generatedFiles = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("DOCUMENT_DIR", ""), "DOCUMENT_DIR");
            File outbox = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
            FileFilter fileFilter = new FileFilter() {
                public boolean accept(File file) {
                    return (file.isFile() && !file.isHidden() && Action2Utils.isOBECFile(file.getName()));
                }
            };
            File[] toOutbox = generatedFiles.listFiles(fileFilter);
            if (toOutbox != null) {
                Arrays.sort(toOutbox, new Comparator<File>() {
                    public int compare(File f1, File f2) {
                        return Long.valueOf(f1.lastModified()).compareTo(f2.lastModified());
                    }
                });
                for (File file : toOutbox) {
                    if (new Date(file.lastModified()).after(startDate) && new Date(file.lastModified()).before(endDate))
                        copyFileToDirectory(file, outbox, false, true);
                }
            }

        } catch (Exception e) {
            logger.error("Unable to copy OBEC files to outbox: {}", LogSafe.exceptionTrace(e));
        }
    }

    public static void createOnEDTOutboxDir() {
        CarlosProperties props = CarlosProperties.getInstance();
        String outboxPath = props.getProperty("ONEDT_OUTBOX", "");
        if (outboxPath == null || outboxPath.trim().isEmpty()) {
            logger.warn("ONEDT_OUTBOX is not configured; skipping outbox directory creation");
            return;
        }
        File dateDir = PathValidationUtils.resolveConfiguredDirectory(outboxPath, "ONEDT_OUTBOX");
        if (!dateDir.exists()) dateDir.mkdirs();
    }

    /**
     * The time of the last Upload-tab open. Both classes read and write the same file, so
     * this delegates to {@link ActionUtils#getOutboxTimestamp()}, which owns its format.
     */
    public static Date getOutboxTimestamp() {
        return ActionUtils.getOutboxTimestamp();
    }

    /** Records the last Upload-tab open; see {@link ActionUtils#setOutboxTimestamp(Date)}. */
    public static void setOutboxTimestamp(Date endDate) {
        ActionUtils.setOutboxTimestamp(endDate);
    }


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static String getTypeDescription(String typeCode, List<TypeListData> data) {

        String typeDesc = "";
        for (TypeListData typeListData : data) {
            if (typeListData.getResourceType().trim().equalsIgnoreCase(typeCode.trim())) {
                typeDesc = typeListData.getDescriptionEn();
                break;
            }
        }
        return typeDesc;
    }

    static DetailDataCustom mapDetailData(DetailDataCustom detailDataK, DetailData detailData, List<TypeListData> data, String serviceIdSent) {

        detailDataK.setCreateTimestamp(detailData.getCreateTimestamp());
        detailDataK.setDescription(detailData.getDescription());
        detailDataK.setModifyTimestamp(detailData.getModifyTimestamp());
        detailDataK.setResourceID(detailData.getResourceID());

        detailDataK.setResourceType(getTypeDescription(detailData.getResourceType(), data));

        detailDataK.setResult(detailData.getResult());
        detailDataK.setStatus(detailData.getStatus());
        detailDataK.setServiceId(serviceIdSent);
        return detailDataK;
    }

    public static void moveFileToDirectory(File srcFile, File destDir, boolean createDestDir, boolean override) throws IOException {
        if (override) {
            File checkFile = PathValidationUtils.validateGeneratedChildPath(srcFile.getName(), destDir);
            if (checkFile.exists()) FileUtils.forceDelete(checkFile);
        }
        FileUtils.moveFileToDirectory(srcFile, destDir, createDestDir);
    }

    public static void copyFileToDirectory(File srcFile, File destDir, boolean createDestDir, boolean override) throws IOException {
        if (override) {
            File checkFile = PathValidationUtils.validateGeneratedChildPath(srcFile.getName(), destDir);
            if (checkFile.exists()) FileUtils.forceDelete(checkFile);
        }
        FileUtils.copyFileToDirectory(srcFile, destDir, createDestDir);
    }

    public static String getServiceId(String filename) {
        String serviceId;
        if (isOHIPFile(filename)) {
            serviceId = filename.substring(2, filename.lastIndexOf("."));
            if (serviceId.length() == 4) {
                serviceId = "0" + serviceId; //for group numbers, it has to be 5 digits
                return serviceId;
            }
            if (serviceId.length() == 6) return serviceId;
        }
        CarlosProperties props = CarlosProperties.getInstance();
        serviceId = props.getProperty("mcedt.service.id");
        return serviceId;
    }

    public static List<String> getServiceIds() {
        return ActionUtils.getServiceIds();
    }

    public static String getDefaultServiceId() {
        CarlosProperties props = CarlosProperties.getInstance();
        String serviceId = props.getProperty("mcedt.service.id");
        return serviceId;
    }
}