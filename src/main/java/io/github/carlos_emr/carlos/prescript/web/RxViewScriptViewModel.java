/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/rx/ViewScript2.jsp} and {@code WEB-INF/jsp/carlosrx/ViewScript2.jsp}.
 *
 * @param carlosRx {@code true} for CARLOS Rx, {@code false} for classic Rx
 * @param demographicNo patient demographic id
 * @param chartContext chart program context token (empty when unset)
 * @param scriptId saved prescription script id (empty when none)
 * @param previewAvailable whether the preview iframe has a prescription to render
 * @param previewIframeSrc URL for the preview iframe
 * @param reprint whether rendering a reprint
 * @param hasVoidedOrder whether any line in the snapshot is voided or superseded
 * @param comment saved prescription comment
 * @param rxFaxEnabled whether {@code RX_FAX} is enabled
 * @param rxSignatureEnabled whether signature capture is enabled
 * @param canWriteScript whether caller may write and edit this prescription (CARLOS Rx)
 * @param canFaxScript whether caller may fax this prescription
 * @param faxTargetSigned whether the persisted script already carries a digital signature
 * @param stampApplied whether the prescriber's stamp was automatically applied on this request
 * @param hasPharmacyFax whether at least one sender account can dial the destination fax
 * @param hasFaxSenderAccount whether at least one fax gateway account exists
 * @param faxDisabled whether fax controls start disabled
 * @param hasPharmacy whether a destination pharmacy was resolved
 * @param pharmacyName destination pharmacy name
 * @param pharmacyFax destination pharmacy fax number
 * @param showFaxExtensionWarning whether destination pharmacy fax contains an extension
 * @param showSignaturePad whether the signature capture iframe should be rendered
 * @param signatureRequestIdKey request parameter name for signature capture
 * @param signatureRequestId issued signature request token
 * @param signatureIframeSrc URL for the signature pad iframe
 * @param satelliteAddresses satellite/multisite clinic address options
 * @param pageSizes selectable print paper sizes
 * @param faxSenders configured fax gateway sender accounts
 * @param drugInfoLinks drug information links for non-custom items
 * @param configJson JSON runtime configuration consumed by the external {@code viewScript.js}
 * @since 2027-01-01
 */
public record RxViewScriptViewModel(
        boolean carlosRx,
        int demographicNo,
        String chartContext,
        String scriptId,
        boolean previewAvailable,
        String previewIframeSrc,
        boolean reprint,
        boolean hasVoidedOrder,
        String comment,
        boolean rxFaxEnabled,
        boolean rxSignatureEnabled,
        boolean canWriteScript,
        boolean canFaxScript,
        boolean faxTargetSigned,
        boolean stampApplied,
        boolean hasPharmacyFax,
        boolean hasFaxSenderAccount,
        boolean faxDisabled,
        boolean hasPharmacy,
        String pharmacyName,
        String pharmacyFax,
        boolean showFaxExtensionWarning,
        boolean showSignaturePad,
        String signatureRequestIdKey,
        String signatureRequestId,
        String signatureIframeSrc,
        List<AddressOption> satelliteAddresses,
        List<PageSizeOption> pageSizes,
        List<FaxSenderOption> faxSenders,
        List<DrugInfoLink> drugInfoLinks,
        String configJson) {

    /**
     * One satellite or multisite clinic address choice.
     *
     * @param index option value index
     * @param name clinic display label
     * @param selected whether preselected for the visit or session default
     */
    public record AddressOption(int index, String name, boolean selected) {
    }

    /**
     * One printable paper size choice.
     *
     * @param value option value ({@code PageSize.Letter}, etc.)
     * @param label display label
     * @param selected whether preselected from session
     */
    public record PageSizeOption(String value, String label, boolean selected) {
    }

    /**
     * One outgoing fax account choice.
     *
     * @param faxNumber outgoing sender fax number
     * @param accountName account display name
     * @param disabled whether this account cannot dial the destination
     * @param selected whether preselected
     */
    public record FaxSenderOption(String faxNumber, String accountName, boolean disabled, boolean selected) {
    }

    /**
     * One drug information link for a non-custom medication.
     *
     * @param genericName generic ingredient name
     * @param brandName brand name
     * @param regionalIdentifier product DIN (empty when absent)
     * @param url fully encoded local drug information URL
     */
    public record DrugInfoLink(String genericName, String brandName, String regionalIdentifier, String url) {
    }
}
