<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Purpose: Share a measurement dialog between clinical forms.
    Features: Read existing measurements, save new values, or import a selection into the calling field.
    Parameters: The caller supplies elementId, measurementType, demographicNo, date of birth and appointmentNo.
    @since 2026-07-07
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<meta id="carlosMeasurementModalConfig" name="carlos-measurement-modal-config"
      content="${carlos:forJsonAttribute(page.measurementModal)}"/>
<carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
<%-- The age boxes of the Rourke pages use this script too. --%>
<carlos:script src="/share/javascript/forms/completed-age.js" defer="defer"/>
<carlos:script src="/js/form/carlosMeasurementModal.js" defer="defer"/>

<style type="text/css">
    .view-height-75-scroll {
        max-height: 75vh;
        overflow-y: auto;
    }

    .measurement-modal-header {
        text-align: center;
        margin: 0;
    }

    .meas-dialog-overlay {
        position: fixed;
        inset: 0;
        background: rgba(0,0,0,0.3);
        z-index: 10000;
        display: flex;
        align-items: center;
        justify-content: center;
    }
    .meas-dialog {
        background: #fff;
        border-radius: 6px;
        box-shadow: 0 4px 20px rgba(0,0,0,0.3);
        max-width: 600px;
        width: 90%;
        max-height: 90vh;
        display: flex;
        flex-direction: column;
    }
    .meas-dialog-body {
        padding: 20px;
        overflow-y: auto;
    }
    .meas-dialog-footer {
        padding: 10px 20px;
        text-align: right;
        border-top: 1px solid #ddd;
    }
    .meas-dialog-footer button {
        margin-left: 8px;
        padding: 6px 18px;
        border: 1px solid #ccc;
        border-radius: 4px;
        cursor: pointer;
        font-size: 14px;
    }
    .meas-dialog-footer .meas-btn-save {
        background: #337ab7;
        color: #fff;
        border-color: #337ab7;
    }
    .meas-refusal { color: #a94442; }
    .meas-toast {
        position: fixed;
        bottom: 20px;
        right: 20px;
        padding: 12px 20px;
        border-radius: 4px;
        color: #fff;
        font-size: 14px;
        z-index: 10001;
        opacity: 0;
        transition: opacity 0.3s;
    }
    .meas-toast-success { background: #5cb85c; }
    .meas-toast-error { background: #d9534f; }
    .meas-toast-visible { opacity: 1; }
</style>
