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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController.ChartNotesAudit;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController.EncounterPrinter;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController.IncludedViewRequest;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController.PdfConverter;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController.RouteRenderer;
import io.github.carlos_emr.carlos.util.Doc2PDF;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What {@link MsgAttachPDFController} renders, converts and prints chart items with. Each is a bean of
 * its own, so that the controller can be tested without a renderer.
 */
@Configuration
class MsgAttachPdfConfiguration {

    @Bean
    RouteRenderer messageRouteRenderer() {
        return (req, res, route) -> new FormTransportContainer(res, new IncludedViewRequest(req, route), route).getHTML();
    }

    @Bean
    PdfConverter messagePdfConverter() {
        return new PdfConverter() {
            @Override
            public void streamPdf(HttpServletRequest req, HttpServletResponse res, String html) {
                Doc2PDF.parseString2PDF(req, res, html);
            }

            @Override
            public String toBase64Pdf(HttpServletRequest req, HttpServletResponse res, String html) {
                return Doc2PDF.parseString2Bin(req, res, html);
            }
        };
    }

    @Bean
    EncounterPrinter messageEncounterPrinter() {
        return MsgEncounterPdfComposer::composeWithChartServices;
    }

    @Bean
    ChartNotesAudit messageChartNotesAudit() {
        return MsgEncounterPdfComposer::recordDisclosed;
    }
}
