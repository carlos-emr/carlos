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

    /**
     * Submits previously uploaded resources for processing.
     *
     * @param resourceIDs {@code List<BigInteger>} of resource IDs, or {@code null} to send no IDs
     * @return {@link ResourceResult} with the submission outcomes
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public ResourceResult submit(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createSubmit();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createSubmit(request), SubmitResponse.class).getReturn();
    }

    /**
     * Uploads resource content and metadata to MCEDT.
     *
     * @param upload {@code List<UploadData>} of resources, or {@code null} to send no upload entries
     * @return {@link ResourceResult} with the upload receipts
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public ResourceResult upload(List<UploadData> upload) throws Faultexception {
        var request = EDT.createUpload();
        if (upload != null) request.getUpload().addAll(upload);
        return call(EDT.createUpload(request), UploadResponse.class).getReturn();
    }

    /**
     * Looks up the details of specific resources.
     *
     * @param resourceIDs {@code List<BigInteger>} of resource IDs, or {@code null} to send no IDs
     * @return {@link Detail} with the requested resource information
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public Detail info(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createInfo();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createInfo(request), InfoResponse.class).getReturn();
    }

    /**
     * Requests deletion of the selected resources.
     *
     * @param resourceIDs {@code List<BigInteger>} of resource IDs, or {@code null} to send no IDs
     * @return {@link ResourceResult} with the deletion outcomes
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public ResourceResult delete(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createDelete();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createDelete(request), DeleteResponse.class).getReturn();
    }

    /**
     * Downloads the contents of the selected resources.
     *
     * @param resourceIDs {@code List<BigInteger>} of resource IDs, or {@code null} to send no IDs
     * @return {@link DownloadResult} containing the resources returned by MCEDT
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public DownloadResult download(List<BigInteger> resourceIDs) throws Faultexception {
        var request = EDT.createDownload();
        if (resourceIDs != null) request.getResourceIDs().addAll(resourceIDs);
        return call(EDT.createDownload(request), DownloadResponse.class).getReturn();
    }

    /**
     * Applies the requested resource changes.
     *
     * @param updates {@code List<UpdateRequest>} of changes, or {@code null} to send no update entries
     * @return {@link ResourceResult} with the update outcomes
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public ResourceResult update(List<UpdateRequest> updates) throws Faultexception {
        var request = EDT.createUpdate();
        if (updates != null) request.getUpdates().addAll(updates);
        return call(EDT.createUpdate(request), UpdateResponse.class).getReturn();
    }

    /**
     * Retrieves the resource types available from MCEDT.
     *
     * @return {@link TypeListResult} describing the available types
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public TypeListResult getTypeList() throws Faultexception {
        return call(EDT.createGetTypeList(EDT.createGetTypeList()), GetTypeListResponse.class).getReturn();
    }

    /**
     * Retrieves one page of resources matching the requested type and status.
     *
     * @param resourceType {@code String} resource type code
     * @param status {@link ResourceStatus} filter
     * @param pageNo {@link BigInteger} page number passed through to MCEDT
     * @return {@link Detail} containing the requested page
     * @throws Faultexception if MCEDT returns a declared EBS fault
     */
    @Override public Detail list(String resourceType, ResourceStatus status, BigInteger pageNo) throws Faultexception {
        var request = EDT.createList();
        request.setResourceType(resourceType);
        request.setStatus(status);
        request.setPageNo(pageNo);
        return call(EDT.createList(request), ListResponse.class).getReturn();
    }
}
