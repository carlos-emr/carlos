/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.DeleteResponse;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DownloadResponse;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.GetTypeListResponse;
import ca.ontario.health.edt.InfoResponse;
import ca.ontario.health.edt.ListResponse;
import ca.ontario.health.edt.ObjectFactory;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.SubmitResponse;
import ca.ontario.health.edt.TypeListResult;
import ca.ontario.health.edt.UpdateRequest;
import ca.ontario.health.edt.UpdateResponse;
import ca.ontario.health.edt.UploadData;
import ca.ontario.health.edt.UploadResponse;
import org.apache.wss4j.common.crypto.Crypto;

import java.math.BigInteger;
import java.util.List;
import java.util.function.Supplier;
import javax.net.ssl.SSLSocketFactory;

/** Document/literal MCEDT operations using the Ministry's generated JAXB wrappers. */
final class EdtPort extends EbsSoapClient<Faultexception> implements EDTDelegate {
    private static final ObjectFactory EDT = new ObjectFactory();

    EdtPort(EdtClientBuilderConfig config, Supplier<Crypto> crypto, SSLSocketFactory tls) {
        super(config, crypto, tls, Faultexception::new);
    }

    @Override public ResourceResult submit(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createSubmit();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createSubmit(request), SubmitResponse.class).getReturn();
    }

    @Override public ResourceResult upload(List<UploadData> upload) throws Faultexception {
        var request = EDT.createUpload();
        if (upload != null) request.getUpload().addAll(upload);
        return call(EDT.createUpload(request), UploadResponse.class).getReturn();
    }

    @Override public Detail info(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createInfo();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createInfo(request), InfoResponse.class).getReturn();
    }

    @Override public ResourceResult delete(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createDelete();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createDelete(request), DeleteResponse.class).getReturn();
    }

    @Override public DownloadResult download(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createDownload();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createDownload(request), DownloadResponse.class).getReturn();
    }

    @Override public ResourceResult update(List<UpdateRequest> updates) throws Faultexception {
        var request = EDT.createUpdate();
        if (updates != null) request.getUpdates().addAll(updates);
        return call(EDT.createUpdate(request), UpdateResponse.class).getReturn();
    }

    @Override public TypeListResult getTypeList() throws Faultexception {
        return call(EDT.createGetTypeList(EDT.createGetTypeList()), GetTypeListResponse.class).getReturn();
    }

    @Override public Detail list(String resourceType, ResourceStatus status, BigInteger pageNo) throws Faultexception {
        var request = EDT.createList();
        request.setResourceType(resourceType);
        request.setStatus(status);
        request.setPageNo(pageNo);
        return call(EDT.createList(request), ListResponse.class).getReturn();
    }
}
