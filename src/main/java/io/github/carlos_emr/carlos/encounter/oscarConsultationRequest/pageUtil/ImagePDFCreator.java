/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
 

package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.IOException;
import java.io.OutputStream;
import jakarta.servlet.http.HttpServletRequest;

import org.openpdf.text.DocumentException;
import org.openpdf.text.pdf.PdfPageEventHelper;

 
public class ImagePDFCreator extends PdfPageEventHelper {

     
    public ImagePDFCreator(HttpServletRequest request, OutputStream os) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    
    
    public void printPdf() throws IOException, DocumentException { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }
}
