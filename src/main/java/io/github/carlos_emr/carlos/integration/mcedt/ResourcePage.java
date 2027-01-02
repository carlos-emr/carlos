/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.io.Serializable;
import java.math.BigInteger;
import java.util.Date;
import java.util.List;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;

/**
 * One page of the files that the Ministry has, as the older MCEDT interface shows it and keeps it in the session. The
 * answer of the service itself cannot be stored with a session.
 *
 * @param pages how many pages the whole list has, or {@code null} if the Ministry did not say
 * @since 2026-12-31
 */
public record ResourcePage(BigInteger pages, List<Resource> files) implements Serializable {

    static ResourcePage of(Detail list) {
        return new ResourcePage(list.getResultSize(), list.getData().stream().map(Resource::of).toList());
    }

    /** One of the files, with what the Ministry said about it. */
    public record Resource(BigInteger resourceID, Date created, String resourceType, String resultCode,
            String resultMessage, ResourceStatus status, String description) implements Serializable {

        private static Resource of(DetailData file) {
            CommonResult result = file.getResult() == null ? new CommonResult() : file.getResult();
            return new Resource(file.getResourceID(), Functions.toDate(file.getCreateTimestamp()), file.getResourceType(),
                    result.getCode(), result.getMsg(), file.getStatus(), file.getDescription());
        }
    }
}
