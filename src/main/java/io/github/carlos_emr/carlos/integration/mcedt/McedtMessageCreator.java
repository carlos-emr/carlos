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
package io.github.carlos_emr.carlos.integration.mcedt;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.util.Appender;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import java.util.List;
import ca.ontario.health.ebs.EbsFault;
import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;

public class McedtMessageCreator {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** @param key the message, whose {@code {0}} is the {@linkplain #reason reason} */
    public static void addFailure(PageMessages messages, String key, Exception failure) {
        messages.addError(key, reason(failure));
    }

    /** What the user is told about a failure. The log has it as well, unless its message says it all. */
    public static String reason(Exception failure) {
        if (!(failure instanceof McedtNoticeException) && !(failure instanceof FileValidationException)) {
            LOGGER.error("An MCEDT operation failed{}", LogSafe.exceptionTrace(failure));
        }
        return exceptionToString(failure);
    }

    public static String responseResultToString(ResponseResult result) {
        boolean isResourcePresent = result.getResourceID() != null;
        Appender appender = new Appender();
        if (isResourcePresent) {
            appender.append(result.getResourceID().toString());
        } else {
            appender.append("Failure:");
        }

        CommonResult commonResult = result.getResult();
        if (commonResult != null) {
            appender.append("-");
            appender.append(commonResult.getCode());
            appender.append("-");
            appender.append(commonResult.getMsg());
        }
        appender.appendNonEmpty(result.getDescription());
        return appender.toString();
    }

    public static String exceptionToString(Exception e) {
        if (e == null) {
            return null;
        }

        if (e instanceof Faultexception) {
            EbsFault fault = ((Faultexception) e).getFaultInfo();
            return faultToString(fault);
        }

        if (e instanceof ca.ontario.health.hcv.Faultexception) {
            EbsFault fault = ((ca.ontario.health.hcv.Faultexception) e).getFaultInfo();
            return faultToString(fault);
        }

        if (e.getMessage() == null) {
            return "";
        }

        return e.getMessage();
    }

    public static String downloadDataToString(DownloadData result) {
        boolean isResourcePresent = (result != null && result.getResourceID() != null);
        Appender appender = new Appender();
        if (isResourcePresent) {
            appender.append(result.getResourceID().toString());
        } else {
            appender.append("Failure:");
        }

        CommonResult commonResult = result.getResult();
        if (commonResult != null) {
            appender.append("-");
            appender.append(commonResult.getCode());
            appender.append("-");
            appender.append(commonResult.getMsg());
        }
        appender.appendNonEmpty(result.getDescription());
        return appender.toString();
    }

    private static String faultToString(EbsFault fault) {
        if (fault == null) {
            return null;
        }
        return fault.getCode() + " " + fault.getMessage();
    }

    public static String resourceResultToString(ResourceResult result) {
        Appender app = new Appender("\n");
        for (ResponseResult r : result.getResponse()) {
            app.append(responseResultToString(r));
        }
        return app.toString();
    }

    public static String downloadResultToString(DownloadResult result) {
        Appender app = new Appender("\n");
        for (DownloadData r : result.getData()) {
            app.append(downloadDataToString(r));
        }
        return app.toString();
    }

    public static String stringListToString(List<String> list) {
        Appender app = new Appender("\n");
        for (String r : list) {
            app.append(r);
        }
        return app.toString();
    }
}
