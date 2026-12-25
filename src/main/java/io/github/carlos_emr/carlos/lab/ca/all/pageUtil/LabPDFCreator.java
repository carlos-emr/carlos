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


/*
 * LabPDFCreator.java
 *
 * Created on November 27, 2007, 9:43 AM
 *
 */

package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.openpdf.text.*;
import org.openpdf.text.Font;
import org.openpdf.text.Rectangle;
import org.openpdf.text.html.simpleparser.HTMLWorker;
import org.openpdf.text.pdf.*;
import org.openpdf.text.pdf.events.PdfPageEventForwarder;
import org.openrtf.text.rtf.RtfWriter2;
import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.printing.FontSettings;
import io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * @author wrighd
 */
public class LabPDFCreator extends PdfPageEventHelper {
    private OutputStream os;
    private boolean isUnstructuredDoc = false;
    private boolean isReportData = Boolean.FALSE;
    private MessageHandler handler;
    private List<MessageHandler> handlers = new ArrayList<MessageHandler>();

    private int versionNum;
    private String[] multiID;
    private String id;

    private Document document;
    private BaseFont bf;
    private Font font;
    private Font boldFont;
    private String dateLabReceived;

    /** Decoded PDFs from ED OBXs, appended after the lab by {@link #addEmbeddedDocuments}. */
    private final List<byte[]> embeddedDocumentsToAppend = new ArrayList<>();

    /** Printed in place of an ED OBX whose PDF is appended to the report. */
    static final String APPENDED_PDF_NOTE = "PDF Report (Appended to end of Laboratory Report)";

    /** Printed in place of an ED OBX that is not a PDF (an image, say), which cannot be appended. */
    static final String NOT_PRINTABLE_NOTE = "Embedded document in a format other than PDF; it cannot be printed.";
    List<String> allLicenseNames = new ArrayList<String>();

    public static byte[] getPdfBytes(String segmentId, String providerNo) throws IOException, DocumentException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();

        LabPDFCreator labPDFCreator = new LabPDFCreator(baos, segmentId, providerNo);
        labPDFCreator.printPdf();

        return (baos.toByteArray());
    }

    public LabPDFCreator() {
        // Default constructor.
    }

    /**
     * Creates a new instance of LabPDFCreator
     */
    public LabPDFCreator(HttpServletRequest request, OutputStream os) {
        this(os, (request.getParameter("segmentID") != null ? request.getParameter("segmentID") : (String) request.getAttribute("segmentID")), (request.getParameter("providerNo") != null ? request.getParameter("providerNo") : (String) request.getAttribute("providerNo")));
    }

    public LabPDFCreator(OutputStream os, String segmentId, String providerNo) {
        this.os = os;
        this.id = segmentId;

        // Retrieve date lab was received by CARLOS
        Hl7TextMessageDao hl7TxtMsgDao = (Hl7TextMessageDao) SpringUtils.getBean(Hl7TextMessageDao.class);
        Hl7TextMessage hl7TextMessage = hl7TxtMsgDao.find(Integer.parseInt(segmentId));
        java.util.Date date = hl7TextMessage.getCreated();
        String stringFormat = "yyyy-MM-dd HH:mm";
        dateLabReceived = UtilDateUtilities.DateToString(date, stringFormat);

        // create handler
        this.handler = Factory.getHandler(id);

        // determine lab version
        String multiLabId = Hl7textResultsData.getMatchingLabs(id);
        this.multiID = multiLabId.split(",");

        int i = 0;
        while (!multiID[i].equals(id)) {
            i++;
        }
        this.versionNum = i + 1;
    }

    //Creates an rtf file for viha rtf labs
    public void printRtf() throws IOException, DocumentException {
        //create an input stream from the rtf string bytes
        byte[] rtfBytes = handler.getOBXResult(0, 0).getBytes();
        try (ByteArrayInputStream rtfStream = new ByteArrayInputStream(rtfBytes)) {
            //create & open the document we are going to write to and its writer
            document = new org.openpdf.text.Document();
            RtfWriter2 writer = RtfWriter2.getInstance(document, os);
            document.setPageSize(org.openpdf.text.PageSize.LETTER);
            document.addTitle("CARLOS Laboratory Report");
            document.addCreator("CARLOS EMR");
            document.open();

            //Create the fonts that we are going to use
            bf = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            font = new Font(bf, 11, Font.NORMAL);
            boldFont = new Font(bf, 12, Font.BOLD);

            //add the patient information
            addRtfPatientInfo();

            //add the results
            writer.importRtfDocument(rtfStream, null);

            document.close();
        } catch (org.openpdf.text.DocumentException e) {
            MiscUtils.getLogger().error("Failed to import RTF document", e);
            throw e;
        }
    }

    public void printPdf() throws IOException, DocumentException {

        // check that we have data to print
        if (handler == null) {
            throw new DocumentException("No lab handler available for PDF generation");
        }

        //Create the document we are going to write to
        document = new Document(PageSize.LETTER);
        PdfWriter writer = PdfWriterFactory.newInstanceWithWrappedFooter(document, os, FontSettings.HELVETICA_10PT);

        try {
            // Add this class's onEndPage handler to the factory-installed PdfPageEventForwarder
            // to preserve deterministic ordering of promo/confidentiality/page-number stampers
            PdfPageEvent existingEvent = writer.getPageEvent();
            if (existingEvent instanceof PdfPageEventForwarder forwarder) {
                forwarder.addPageEvent(this);
            } else {
                writer.setPageEvent(this);
            }

            document.addTitle("CARLOS Laboratory Report");
            document.addCreator("CARLOS EMR");
            document.open();

            //Create the fonts that we are going to use
            bf = PdfFonts.createFont(BaseFont.TIMES_ROMAN, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            font = new Font(bf, 9, Font.NORMAL);
            boldFont = new Font(bf, 10, Font.BOLD);

            // add the header table containing the patient and lab info to the document
            createInfoTable();

            // add the tests and test info for each header
            ArrayList<String> headers = handler.getHeaders();
            for (int i = 0; i < headers.size(); i++) {

                String specimenSource = null;
                String specimenDescription = null;

                if ((handler instanceof MEDITECHHandler) && ("MIC".equals(((MEDITECHHandler) handler).getSendingApplication()))) {
                    specimenSource = ((MEDITECHHandler) handler).getSpecimenSource(i);
                    specimenSource = "SPECIMEN SOURCE: " + specimenSource;
                    specimenDescription = ((MEDITECHHandler) handler).getSpecimenDescription(i);
                    specimenDescription = "SPECIMEN DESCRIPTION: " + specimenDescription;
                }

                addLabCategory(headers.get(i), specimenSource, specimenDescription);
            }

            // `handlers` is a secondary handler list for multi-segment lab messages.
            // In the common single-handler case the list is empty, making this loop a no-op.
            for (MessageHandler extraHandler : handlers) {
                ArrayList<String> extraHeaders = extraHandler.getHeaders();
                for (int i = 0; i < extraHeaders.size(); i++)
                    addLabCategory(extraHeaders.get(i), extraHandler);
            }


            // add end of report table
            PdfPTable table = new PdfPTable(1);
            table.setWidthPercentage(100);
            PdfPCell cell = new PdfPCell();
            cell.setBorder(0);
            cell.setPhrase(PdfFonts.phrase("  ", font));
            table.addCell(cell);
            cell.setBorder(15);
            cell.setBackgroundColor(new Color(210, 212, 255));
            if (handler.getMsgType().equals("CLS")) {
                cell.setPhrase(PdfFonts.phrase("Legend:  A=Abnormal  L=Low  H=High  C=Critical", boldFont));
            } else {
                cell.setPhrase(PdfFonts.phrase("END OF REPORT", boldFont));
            }
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(cell);
            document.add(table);

            if (handler.getMsgType().equals("ExcellerisON")) {
                PdfPTable table2 = new PdfPTable(1);
                table2.setWidthPercentage(100);
                for (String x : allLicenseNames) {
                    PdfPCell cell2 = new PdfPCell();
                    cell2.setBorder(0);
                    cell2.setPhrase(PdfFonts.phrase(x, new Font(bf, 9, Font.NORMAL)));
                    table2.addCell(cell2);
                }
                document.add(table2);
            }
        } finally {
            document.close();
            if (writer != null) {
                writer.close();
            }
        }

        os.flush(); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- binary PDF stream flush
    }

    /**
     * Writes {@code currentPDF} followed by the lab's embedded documents to {@code os}.
     *
     * <p>{@code currentPDF} must live in an allowed temp directory (see
     * {@link PathValidationUtils#validateUpload(File)}); every caller renders the lab into a
     * secure temp file first. A source anywhere else is refused and nothing is written, and the
     * failure is reported to the caller without patient filenames or exception messages.</p>
     *
     * @throws IOException if any required PDF cannot be included
     */
    public void addEmbeddedDocuments(File currentPDF, OutputStream os) throws IOException {
        List<Object> alist = new ArrayList<Object>();

        try {
            File validatedPDF = PathValidationUtils.validateUpload(currentPDF);
            try (InputStream mainPDF = new FileInputStream(validatedPDF)) {
                alist.add(mainPDF);

                for (byte[] pdf : embeddedDocumentsToAppend) {
                    alist.add(new ByteArrayInputStream(pdf));
                }

                ConcatPDF.concatRequired(alist, os);
            }
        } catch (Exception e) {
            // A missing or invalid lab/attachment must not become a successful partial PDF.
            // Causes can contain patient filenames; callers often log the exception they receive.
            MiscUtils.getLogger().error("Lab PDF source rejected or assembly failed ({})", e.getClass().getSimpleName());
            throw new IOException("Lab PDF could not be assembled completely");
        }
    }

    /*
     * Given the name of a lab category this method will add the category
     * header, the test result headers and the test results for that category.
     */
    private void addLabCategory(String header, MessageHandler extraHandler) throws DocumentException {
        addLabCategory(header, extraHandler, null, null);
    }

    private void addLabCategory(String header, String specimenSource, String specimenDescription) throws DocumentException {
        addLabCategory(header, null, specimenSource, specimenDescription);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void addLabCategory(String header, MessageHandler extraHandler, String specimenSource, String specimenDescription) throws DocumentException {
        String currentLicenseNo = null, lastLicenseNo = null;

        MessageHandler handler = (extraHandler != null) ? extraHandler : this.handler;
        if (handler.getMsgType().equals("PATHL7")) {
            this.isUnstructuredDoc = ((PATHL7Handler) handler).unstructuredDocCheck(header);
        } else if (handler.getMsgType().equals("CLS")) {
            this.isUnstructuredDoc = ((CLSHandler) handler).isUnstructured();
        }

        PdfPCell cell = new PdfPCell();
        float[] mainTableWidths;
        PdfPTable table = null;

        this.isReportData = Boolean.FALSE;
        if ((handler instanceof MEDITECHHandler meditech && meditech.isReportData() && meditech.isNarrative(header))
                || (handler instanceof PATHL7Handler && ((PATHL7Handler) handler).isReportData())) {

            // The last column holds only the date beside the first line of the report.
            table = new PdfPTable(new float[] {50f, 28f, 22f});
            table.setWidthPercentage(100);
            // A long result starts below the patient information; moved to the next page as a whole, it
            // would leave a first page that looks like an empty report.
            table.setSplitLate(false);
            this.isReportData = Boolean.TRUE;

			
		} else {
		
			if (isUnstructuredDoc){
				if (handler.getMsgType().equals("CLS"))
				{
					mainTableWidths = new float[] { 5f, 10f, 3f, 2f};
				} else
				{
					mainTableWidths = new float[] { 5f, 12f, 3f};
				}
			}else {
				if (handler.getMsgType().equals("ExcellerisON")) {
					mainTableWidths = new float[] {5f, 3f, 1f, 3f, 2f, 4f, 2f, 2f };
				} else {
					mainTableWidths = new float[] {5f, 3f, 1f, 3f, 2f, 4f, 2f };
				}
			}
		
			table = new PdfPTable(mainTableWidths);
			table.setWidthPercentage(100);
			
			if (isUnstructuredDoc){
				// The table will only render in the PDF if more than 1 row is added to the table
				table.setHeaderRows(1);
			}
			else {
				// The table will only render in the PDF if more than 3 rows is added to the table
				table.setHeaderRows(3);
			}
	
			// category name
			if (!isUnstructuredDoc){
				
				// blank filler
				cell.setPadding(3);
				cell.setPhrase(PdfFonts.phrase("  ", font));
				cell.setBorder(0);				
				if (handler.getMsgType().equals("ExcellerisON")) {
					cell.setColspan(8);
				} else { 
					cell.setColspan(7);
				}
				table.addCell(cell);
				
				// lab title. ie: PT Panel, CBC
				cell.setBorder(15);
				cell.setPadding(3);
				cell.setColspan(2);
				cell.setPhrase(PdfFonts.phrase(header.replaceAll("<br\\s*/*>", "\n"),
						new Font(bf, 12, Font.BOLD)));
				table.addCell(cell);
				
				// place holder after lab title
				cell.setPhrase(PdfFonts.phrase("  ", font));
				cell.setBorder(0);
				if (handler.getMsgType().equals("ExcellerisON")) {
					cell.setColspan(6);
				} else {
					cell.setColspan(5);
				}
				table.addCell(cell);
			}

            // table headers
            if (isUnstructuredDoc) {
                cell.setColspan(1);
                cell.setBorder(Rectangle.BOX);
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setBackgroundColor(new Color(210, 212, 255));
                cell.setPhrase(PdfFonts.phrase("Test Name(s)", boldFont));
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Result", boldFont));
                table.addCell(cell);

                if (handler.getMsgType().equals("CLS")) {
                    cell.setPhrase(PdfFonts.phrase("Date/Time Collected", boldFont));
                    table.addCell(cell);
                    cell.setPhrase(PdfFonts.phrase("Status", boldFont));
                    table.addCell(cell);
                } else {
                    cell.setPhrase(PdfFonts.phrase("Date/Time Completed", boldFont));
                    table.addCell(cell);
                }

            } else {

                if ((handler instanceof MEDITECHHandler) && ("MIC".equals(((MEDITECHHandler) handler).getSendingApplication()))) {

                    cell.setPhrase(PdfFonts.phrase(specimenSource, boldFont));
                    if (handler.getMsgType().equals("ExcellerisON")) {
                        cell.setColspan(8);
                    } else {
                        cell.setColspan(7);
                    }

                    cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                    table.addCell(cell);
                    cell.setColspan(1);


                    cell.setPhrase(PdfFonts.phrase(specimenDescription, boldFont));
                    cell.setColspan(7);
                    cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                    table.addCell(cell);
                    cell.setColspan(1);
                }

                cell.setColspan(1);
                cell.setBorder(Rectangle.BOX);
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setBackgroundColor(new Color(210, 212, 255));
                cell.setPhrase(PdfFonts.phrase("Test Name(s)", boldFont));
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Result", boldFont));
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Abn", boldFont));
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Reference Range", boldFont));
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Units", boldFont));
                table.addCell(cell);
                if (handler.getMsgType().equals("CLS")) {
                    cell.setPhrase(PdfFonts.phrase("Date/Time Collected", boldFont));
                } else {
                    cell.setPhrase(PdfFonts.phrase("Date/Time Completed", boldFont));
                }
                table.addCell(cell);
                cell.setPhrase(PdfFonts.phrase("Status", boldFont));
                table.addCell(cell);

                if (handler.getMsgType().equals("ExcellerisON")) {
                    cell.setPhrase(PdfFonts.phrase("Lab Lic #", boldFont));
                    table.addCell(cell);
                }

            }
        } // end alternate to Meditech Unstructured doc.

        // add test results
        int obrCount = handler.getOBRCount();

        // reset the borders
        cell.setBorder(Rectangle.NO_BORDER);

			for (int j = 0; j < obrCount; j++) {
				boolean obrFlag = false;
				int obxCount = handler.getOBXCount(j);

				if (handler.getMsgType().equals("ExcellerisON") && header.equals(handler.getObservationHeader(j, 0))) {
					String orderRequestStatus = ((ExcellerisOntarioHandler) handler).getOrderStatus(j);
					int obrCommentCount = handler.getOBRCommentCount(j);

					if (orderRequestStatus.equals(ExcellerisOntarioHandler.OrderStatus.DELETED.getDescription())) { continue; }

					if (obxCount == 0 && (!orderRequestStatus.isEmpty() || obrCommentCount > 0)) {
						cell.setHorizontalAlignment(Element.ALIGN_LEFT);
						cell.setBackgroundColor( Color.WHITE );
						cell.setPhrase(PdfFonts.phrase(handler.getOBRName(j), boldFont));
						cell.setColspan(1);
						table.addCell(cell);
						cell.setPhrase(PdfFonts.phrase(((ExcellerisOntarioHandler) handler).getOrderStatus(j), new Font(bf, 9, Font.NORMAL)));
						cell.setColspan(7);
						table.addCell(cell);
						obrFlag = true;
					}
				}

				for (int k = 0; k < obxCount; k++) {
					
					if (handler.getMsgType().equals("ExcellerisON")) {
						lastLicenseNo = currentLicenseNo;
						currentLicenseNo = ((ExcellerisOntarioHandler) handler).getLabLicenseNo(j, k);
						String licenseName = ((ExcellerisOntarioHandler) handler).getLabLicenseName(j, k);
						if (!allLicenseNames.contains(licenseName)) {
							allLicenseNames.add(licenseName);
						}
					}
					
					cell.setHorizontalAlignment(Element.ALIGN_LEFT);
					cell.setBorder(Rectangle.BOTTOM);
					if (handler.getOBXCommentCount(j, k) > 0) {
						cell.setBorder( Rectangle.NO_BORDER );
					}
					cell.setBorderColor( Color.LIGHT_GRAY );
					cell.setBackgroundColor( Color.WHITE );
					
					String obxName = MessageHandler.displayName(handler, j, k, "Unnamed test");
					
					boolean isAllowedDuplicate = false;
					if (handler.getMsgType().equals("PATHL7")){
						//if the obxidentifier and result name are any of the following, they must be displayed (they are the Excepetion to Excelleris TX/FT duplicate result name display rules)
						if ((handler.getOBXName(j, k).equals("Culture") && handler.getOBXIdentifier(j, k).equals("6463-4")) || 
								(handler.getOBXName(j, k).equals("Organism") && (handler.getOBXIdentifier(j, k).equals("X433") || handler.getOBXIdentifier(j, k).equals("X30011")))){
		   					isAllowedDuplicate = true;
		   				}
					}
					// ensure that the result is a real result
					// The sections of an Epsilon report are its test codes. DNS is only needed for MDS messages.
					if (!obxName.isEmpty() && (handler.getMsgType().equals("EPSILON")
							? header.equals(handler.getOBXIdentifier(j, k))
							: !handler.getOBXResultStatus(j, k).equals("DNS") && header.equals(MessageHandler.headingOf(handler, j, k)))) {
						String obrName = handler.getOBRName(j);
						// add the obrname if necessary

						boolean showOBRTestName = ( !(obxName.contains(obrName) && obxCount < 2 && !isUnstructuredDoc) );
						// For 'ExcellerisON' type reports, showing test names (OBR4.2) for all OBRs is required.
						if (handler.getMsgType().equals("ExcellerisON")) {
							showOBRTestName = !isUnstructuredDoc;
						}
						if ( !obrFlag && !obrName.isEmpty() && showOBRTestName) {
							cell.setPhrase(PdfFonts.phrase(obrName, boldFont));
							if (handler.getMsgType().equals("ExcellerisON")) {
								cell.setColspan(1);
							} else {
								cell.setColspan(7);
							}
							cell.setBorderColor(Color.BLACK);
							table.setWidthPercentage(100);
							table.addCell(cell);
							if (handler.getMsgType().equals("ExcellerisON")) {
								cell.setPhrase(PdfFonts.phrase(((ExcellerisOntarioHandler) handler).getOrderStatus(j), new Font(bf, 9, Font.NORMAL)));
								cell.setColspan(7);
								table.addCell(cell);
							}
							cell.setBorderColor( Color.LIGHT_GRAY );
							cell.setColspan(1);
							obrFlag = true;
						}

                        // Rows of one test show its name once; without a code only the name tells two tests apart.
                        boolean anotherName = k > 0 && StringUtils.isBlank(handler.getOBXCode(j, k))
                                && !obxName.equals(MessageHandler.displayName(handler, j, k - 1, "Unnamed test"));

                        // add the obx results and info
                        Font lineFont = new Font(bf, 9, Font.NORMAL, getTextColor(handler, j, k));

                        if (this.isReportData) {
                            cell.setColspan(3);
                            cell.setBorder(Rectangle.NO_BORDER);
                            cell.setBorderColor(Color.WHITE);
                            cell.setPadding(0);
                            cell.setPaddingLeft(10);

                            if (handler instanceof MEDITECHHandler && k == 0 && !obxName.equals(header) && !obxName.equals(obrName)) {
                                cell.setPhrase(PdfFonts.phrase(obxName, boldFont));
                                table.addCell(cell);
                            }
                            if (handler instanceof PATHL7Handler &&
                                    StringUtils.isEmpty(((PATHL7Handler) handler).getOBXSubId(j, k))) {
                                PdfPTable infoTable = new PdfPTable(2);
                                infoTable.setWidthPercentage(100);
                                // A long value may go on over the page; its name is never left alone at the foot of one.
                                infoTable.setSplitLate(false);
                                infoTable.setHeaderRows(1);
                                cell.setPhrase(PdfFonts.phrase(obxName.replaceAll("<br\\s*/*>", " "), lineFont));
                                infoTable.addCell(cell);
                                cell.setPhrase(PdfFonts.phrase(resultText(handler, j, k).replaceAll("<br\\s*/*>", "\n"), lineFont));
                                infoTable.addCell(cell);
                                // The row spans every column: a half-filled last row is never printed.
                                PdfPCell infoCell = new PdfPCell(infoTable);
                                infoCell.setBorder(Rectangle.NO_BORDER);
                                infoCell.setPaddingBottom(4);
                                infoCell.setColspan(3);
                                table.addCell(infoCell);
                            } else {
                                String data = resultText(handler, j, k);
                                if (data.isEmpty()) {
                                    data = "\n";
                                }
                                data = data.replaceAll("<br\\s*/*>", "\n");
                                int colspan = cell.getColspan();

                                if (j == 0 && k == 0) {
                                    // Only the first line gives room to the date; the lines below it keep the full width.
                                    String[] firstLineAndRest = data.split("\n", 2);
                                    cell.setColspan(colspan - 1);
                                    cell.setPhrase(PdfFonts.phrase(firstLineAndRest[0], lineFont));
                                    table.addCell(cell);

                                    cell.setColspan(1);
                                    int ha = cell.getHorizontalAlignment();
                                    cell.setHorizontalAlignment(PdfPCell.ALIGN_RIGHT);
                                    cell.setPhrase(PdfFonts.phrase(handler.getTimeStamp(j, k), lineFont));
                                    table.addCell(cell);
                                    cell.setHorizontalAlignment(ha);

                                    if (firstLineAndRest.length > 1 && !firstLineAndRest[1].isEmpty()) {
                                        cell.setColspan(colspan);
                                        cell.setPhrase(PdfFonts.phrase(firstLineAndRest[1], lineFont));
                                        table.addCell(cell);
                                    }
                                } else {
                                    cell.setPhrase(PdfFonts.phrase(data, lineFont));
                                    table.addCell(cell);
                                }

                            }

                        } else if (isUnstructuredDoc) {

                            //if there are duplicate obxNames, display only the first
                            cell.setBorder(Rectangle.NO_BORDER);
                            cell.setPadding(0);
                            cell.setPaddingTop(3);

                            if (!"MEDITECH".equalsIgnoreCase(handler.getMsgType())) {
                                if ((k > 0 && !anotherName && handler.getOBXIdentifier(j, k).equalsIgnoreCase(handler.getOBXIdentifier(j, k - 1)) && (obxCount > 1))
                                        || (obxName.equalsIgnoreCase(obrName))) {
                                    cell.setPhrase(PdfFonts.phrase("", lineFont));
                                    table.addCell(cell);
                                } else {
                                    String indent = "   ";
                                    if (handler.getMsgType().equals("ExcellerisON")) {
                                        indent = "";
                                    }
                                    if (!StringUtils.isEmpty(indent)) {
                                        cell.setPaddingLeft(3);
                                        indent = "";
                                    }
                                    cell.setPhrase(PdfFonts.phrase((obrFlag ? indent : "") + obxName, lineFont));
                                    table.addCell(cell);
                                    cell.setPaddingLeft(0);
                                }
                            }

                            cell.setPhrase(PdfFonts.phrase(resultText(handler, j, k).replaceAll("<br\\s*/*>", "\n").replace("\t", "\u00a0\u00a0\u00a0\u00a0"), lineFont));
                            table.addCell(cell);

                            //if there are duplicate Times, display only the first
                            if (!"MEDITECH".equalsIgnoreCase(handler.getMsgType())) {
                                if (k > 0 && handler.getTimeStamp(j, k).equals(handler.getTimeStamp(j, k - 1)) && (obxCount > 1)) {
                                    cell.setPhrase(PdfFonts.phrase("", lineFont));
                                    table.addCell(cell);
                                } else {
                                    cell.setPhrase(PdfFonts.phrase(handler.getTimeStamp(j, k), lineFont));
                                    table.addCell(cell);
                                }
                            }

                            if (handler.getMsgType().equals("CLS")) {
                                cell.setPhrase(PdfFonts.phrase(handler.getOBXResultStatus(j, k), lineFont));
                                table.addCell(cell);
                            }

                            if (handler.getMsgType().equals("ExcellerisON")) {
                                cell.setPhrase(PdfFonts.phrase(!StringUtils.equals(currentLicenseNo, lastLicenseNo) ? StringUtils.defaultString(currentLicenseNo) : "", lineFont));
                                table.addCell(cell);
                            }
                            cell.setBorder(Rectangle.BOTTOM);
                            cell.setPadding(5);
                        } else {

                            if (!isAllowedDuplicate
                                    && (obxCount > 1)
                                    && k > 0
                                    && !anotherName
                                    && StringUtils.equals(handler.getOBXCode(j, k), handler.getOBXCode(j, k - 1))
                                    && (handler.getOBXValueType(j, k).equals("TX") || handler.getOBXValueType(j, k).equals("FT"))) {
                                cell.setPhrase(PdfFonts.phrase("", lineFont));
                                table.addCell(cell);
                            } else {
                                String indent = "   ";
                                if (handler.getMsgType().equals("ExcellerisON")) {
                                    indent = "";
                                }
                                if (!StringUtils.isEmpty(indent)) {
                                    cell.setPaddingLeft(3);
                                    indent = "";
                                }
                                cell.setPhrase(PdfFonts.phrase((obrFlag ? indent : "") + obxName, lineFont));
                                table.addCell(cell);
                                cell.setPaddingLeft(0);

                            }

                            boolean isLongText = false;

                            if ((handler.getMsgType().equals("ExcellerisON") || handler.getMsgType().equals("PATHL7")) && StringUtils.isEmpty(handler.getOBXReferenceRange(j, k))) {
                                if ("FT".equals(handler.getOBXValueType(j, k)) && StringUtils.isBlank(handler.getOBXAbnormalFlag(j, k)) && (StringUtils.isEmpty(handler.getOBXReferenceRange(j, k)) && StringUtils.isEmpty(handler.getOBXUnits(j, k)))) {
                                    isLongText = true;
                                }
                            }

                            if (handler.getMsgType().equals("PATHL7")) {

                                if (handler.isOBXEmbeddedDocument(j, k)) {
                                    cell.setPhrase(PdfFonts.phrase(embeddedDocumentResult(handler, j, k).replaceAll("<br\\s*/*>", "\n"), lineFont));
                                    table.addCell(cell);
                                } else {
                                    cell.setPhrase(PdfFonts.phrase(handler.getOBXResult(j, k).replaceAll("<br\\s*/*>", "\n").replace("\t", "\u00a0\u00a0\u00a0\u00a0"), lineFont));
                                    //if this PATHL7 result is from CDC/SG and is greater than 100 characters
                                    if ((handler.getOBXResult(j, k).length() > 100) && (handler.getPatientLocation().equals("SG") || handler.getPatientLocation().equals("CDC"))) {

										//if the Abn, Reference Range and Units are empty or equal to null, give the long result the use of those columns
										if (( handler.getOBXAbnormalFlag(j, k) == null ||handler.getOBXAbnormalFlag(j, k).isEmpty()) &&
										( handler.getOBXReferenceRange(j, k) == null || handler.getOBXReferenceRange(j, k).isEmpty()) &&
										(handler.getOBXUnits(j, k) == null || handler.getOBXUnits(j, k).isEmpty())){
											isLongText = true;
											cell.setColspan(4);
											table.addCell(cell);
										}else {
											//else use the 6 remaining columns, and add a new empty cell that takes the first two columns(Test & Results). 
											//This will allow the corresponding Abn, RR and Units to be printed beneath the long result in the appropriate columns
											cell.setColspan(6);
											table.addCell(cell);
											cell.setPhrase(PdfFonts.phrase("", lineFont));
											cell.setColspan(2);
											table.addCell(cell);
										}
									}else {
										if (isLongText) {
											cell.setColspan(4);
										}
										// cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
										table.addCell(cell);
									}
									cell.setColspan(1);
								}
								
								
								
							} else { // end PATHHL7 labs
								
								if (isLongText) {
									cell.setColspan(4);
								}
								if (handler.isOBXEmbeddedDocument(j, k)) {
									// Any lab type's ED OBX: the shared loader decides what prints, as on screen.
									cell.setPhrase(PdfFonts.phrase(embeddedDocumentResult(handler, j, k).replaceAll("<br\\s*/*>", "\n"), lineFont));
									table.addCell(cell);
								} else if (handler instanceof ExcellerisOntarioHandler && !((ExcellerisOntarioHandler) handler).getOBXSubId(j, k).isEmpty()) {
									cell.setPhrase(PdfFonts.phrase(((ExcellerisOntarioHandler) handler).getOBXSubIdWithObservationValue(j, k).replaceAll("<br\\s*/*>", "\n"), lineFont));
									table.addCell(cell);
								} else {
									cell.setPhrase(PdfFonts.phrase(handler.getOBXResult(j, k).replaceAll("<br\\s*/*>", "\n"), lineFont));
									table.addCell(cell);
								}
								cell.setColspan(1);
							}

                            String abnFlag = handler.getOBXAbnormalFlag(j, k);

                            if (!isLongText) {//if the Abn, RR and Unit columns have not been occupied above
                                if (handler.getMsgType().equals("PATHL7")) {
                                    cell.setPhrase(PdfFonts.phrase(abnFlag, lineFont));
                                } else if ("CLS".equals(handler.getMsgType())) {
                                    cell.setPhrase(PdfFonts.phrase(StringUtils.trimToEmpty(abnFlag), lineFont));
                                } else if ("ExcellerisON".equals(handler.getMsgType())) {
                                    cell.setPhrase(PdfFonts.phrase(StringUtils.trimToEmpty(abnFlag), lineFont));
                                } else {
                                    if (StringUtils.isBlank(abnFlag))
                                        abnFlag = "N";
                                    cell.setPhrase(PdfFonts.phrase(abnFlag, lineFont));
                                }

                                table.addCell(cell);
                                // Handler break markers are layout, while all other range text stays literal in the PDF.
                                String referenceRange = StringUtils.defaultString(handler.getOBXReferenceRange(j, k))
                                        .replaceAll("(?i)<br\\s*/?>", "\n");
                                cell.setPhrase(PdfFonts.phrase(referenceRange, lineFont));
                                table.addCell(cell);
                                cell.setPhrase(PdfFonts.phrase(handler.getOBXUnits(j, k), lineFont));
                                table.addCell(cell);
                            }// end of isLongText

                            cell.setPhrase(PdfFonts.phrase(handler.getTimeStamp(j, k), lineFont));
                            table.addCell(cell);

                            String status = handler.getOBXResultStatus(j, k);
                            if (handler.isTestResultBlocked(j, k)) {
                                if (!StringUtils.isEmpty(status)) {
                                    status += "/";
                                }
                                status += "BLOCKED";
                            }

                            cell.setPhrase(PdfFonts.phrase(status, lineFont));

                            table.addCell(cell);

                            if (handler.getMsgType().equals("ExcellerisON")) {
                                cell.setPhrase(PdfFonts.phrase(!StringUtils.equals(currentLicenseNo, lastLicenseNo) ? StringUtils.defaultString(currentLicenseNo) : "", lineFont));
                                table.addCell(cell);

                            }
                        } // end else not unstructured.

                        // add obx comments
                        if (handler.getOBXCommentCount(j, k) > 0) {
                            cell.setBorder(Rectangle.BOTTOM);

                            //	cell.setBorderColor(Color.white);

                            for (int l = 0; l < handler.getOBXCommentCount(j, k); l++) {

                                cell.setPhrase(PdfFonts.phrase("", font));
                                cell.setColspan(1);
                                table.addCell(cell);

                                if (handler.getMsgType().equals("ExcellerisON")) {
                                    cell.setColspan(8);
                                } else {
                                    cell.setColspan(7);
                                }
                                cell.setPhrase(PdfFonts.phrase(handler.getOBXComment(j, k, l).replaceAll("<br\\s*/*>", "\n"), font));
                                table.addCell(cell);

                            }

                            cell.setBorderColor(Color.LIGHT_GRAY);
                            cell.setColspan(1);
                        }
                        cell.setColspan(1);
                        // end if not DNS
                    } else if (
                            (handler.getMsgType().equals("EPSILON") && header.equals(handler.getOBXIdentifier(j, k)) && obxName.isEmpty())
                                    // Only under this OBR's own heading: a two-exam report has a heading per exam, and
                                    // the report text printed once under each of them.
                                    || (handler.getMsgType().equals("MEDITECH") && obxName.isEmpty()
                                        && header.equals(MessageHandler.headingOf(handler, j, k)))
                    ) {

                        cell.setBorder(Rectangle.NO_BORDER);
                        cell.setBorderColor(Color.WHITE);
                        cell.setPadding(0);
                        cell.setPaddingLeft(10);
                        cell.setColspan(7);

                        table.setWidthPercentage(100);
                        cell.setPhrase(PdfFonts.phrase(resultText(handler, j, k).replaceAll("<br\\s*/*>", "\n"), font));
                        table.addCell(cell);
                        for (int l = 0; l < handler.getOBXCommentCount(j, k); l++) {
                            cell.setPhrase(PdfFonts.phrase(handler.getOBXComment(j, k, l).replaceAll("<br\\s*/*>", "\n"), font));
                            table.addCell(cell);
                        }

                        cell.setColspan(1);
                        cell.setBorder(Rectangle.BOTTOM);
                        cell.setBorderColor(Color.LIGHT_GRAY);
                        cell.setPadding(5);
                    }

				}

				// add obr comments
				if (header.equals(MessageHandler.headingOf(handler, j, 0))) {
					// Every comment row spans the whole results table. The span is fixed here and
					// set again on every pass: reading it back from the shared cell shrank it by
					// one column per comment, so later comments shared rows and drifted.
					int commentSpan = handler.getMsgType().equals("ExcellerisON") ? 8 : 7;
					// cell.setHorizontalAlignment(Element.ALIGN_LEFT);
					for (int k = 0; k < handler.getOBRCommentCount(j); k++) {
						cell.setColspan(commentSpan);
						// the obrName should only be set if it has not been
						// set already which will only have occured if the
						// obx name is "" or if it is the same as the obr name
						if (!obrFlag && MessageHandler.displayName(handler, j, 0, "unnamed").isEmpty() && !handler.getMsgType().equals("ExcellerisON")) {

                                cell.setPhrase(PdfFonts.phrase(handler.getOBRName(j),
                                        boldFont));
                                table.addCell(cell);
                                obrFlag = true;
                            }

                            if (handler.getMsgType().equals("TRUENORTH")) {
                                try {
                                    Phrase phrase = PdfFonts.phrase("", font);
                                    StringReader strReader = new StringReader(handler.getOBRComment(j, k));
                                    List<Element> parsed = HTMLWorker.parseToList(strReader, null);
                                    strReader.close();
                                    // parseToList returns elements, not strings: the former String
                                    // cast threw and failed the whole lab PDF for a TRUENORTH report
                                    // with an OBR comment (#5046). Keep each element's text.
                                    for (Element element : parsed) {
                                        for (Element part : element.getChunks()) {
                                            if (part instanceof Chunk chunk) {
                                                PdfFonts.addText(phrase, chunk.getContent(), font);
                                            }
                                        }
                                        PdfFonts.addText(phrase, "\n", font);
                                    }
                                    cell.setPhrase(phrase);
                                } catch (Exception e) {
                                    throw new ExceptionConverter(e);
                                }

                            } else {
                                cell.setColspan(1);
                                cell.setPhrase(PdfFonts.phrase("", font));
                                table.addCell(cell);
                                cell.setColspan(commentSpan - 1);
                                cell.setPhrase(PdfFonts.phrase(handler.getOBRComment(j, k)
                                        .replaceAll("<br\\s*/*>", "\n"), font));
                            }
                            table.addCell(cell);
                            cell.setPadding(3);
                        }
                        cell.setColspan(1);
                    }
            } // for (j)

        // OpenPDF leaves out an unfinished last row without notice; fill it so nothing is lost.
        table.getDefaultCell().setBorder(Rectangle.NO_BORDER);
        table.completeRow();
        document.add(table);

    }

    /** Style the effective flag while leaving the full OBX-8 text available for display. */
    static Color getTextColor(MessageHandler handler, int order, int observation) {
        String flags = handler.getOBXAbnormalFlag(order, observation);
        return switch (MessageHandler.measurementFlag(handler, order, observation, flags)) {
            case "A" -> Color.RED;
            case "L" -> Color.BLUE;
            default -> Color.BLACK;
        };
    }


    /*
     *  createInfoTable creates and adds the table at the top of the document
     *  which contains the patient and lab information
     */
    private void createInfoTable() throws DocumentException {

        //Create patient info table
        PdfPCell cell = new PdfPCell();
        cell.setBorder(0);
        float[] pInfoWidths = {2f, 4f, 3f, 2f};
        PdfPTable pInfoTable = new PdfPTable(pInfoWidths);
        cell.setPhrase(PdfFonts.phrase("Patient Name: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getPatientName(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Home Phone: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getHomePhone(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Date of Birth: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getDOB(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Work Phone: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getWorkPhone(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Age: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getAge(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Sex: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getSex(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Health Care #: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getHealthNum(), font));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getMsgType().equals("ExcellerisON") ? "Reported by: " : "Patient Location: ", boldFont));
        pInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getPatientLocation(), font));
        pInfoTable.addCell(cell);

        //Create results info table
        PdfPTable rInfoTable = new PdfPTable(2);
        cell.setPhrase(PdfFonts.phrase("Date of Service: ", boldFont));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getServiceDate(), font));
        rInfoTable.addCell(cell);
		if (handler.getMsgType().equals("ExcellerisON")) {
			cell.setPhrase(PdfFonts.phrase("Reported on: ", boldFont));
			rInfoTable.addCell(cell);
			cell.setPhrase(PdfFonts.phrase(((ExcellerisOntarioHandler) handler).getReportStatusChangeDate(), font));
			rInfoTable.addCell(cell);
		}
        cell.setPhrase(PdfFonts.phrase("Date Received: ", boldFont));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(dateLabReceived, font));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Report Status: ", boldFont));
        rInfoTable.addCell(cell);
        if (handler.getMsgType().equals("PATHL7")) {
            cell.setPhrase(PdfFonts.phrase(handler.getOrderStatus(), font));
            rInfoTable.addCell(cell);
        } else {

            cell.setPhrase(PdfFonts.phrase(handler.getOrderStatus(), font));
            rInfoTable.addCell(cell);
        }
        cell.setPhrase(PdfFonts.phrase("Client Ref. #: ", boldFont));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getClientRef(), font));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Accession #: ", boldFont));
        rInfoTable.addCell(cell);
        cell.setPhrase(PdfFonts.phrase(handler.getAccessionNum(), font));
        rInfoTable.addCell(cell);
        if (handler.getMsgType().equals("ExcellerisON") && !((ExcellerisOntarioHandler) handler).getAlternativePatientIdentifier().isEmpty()) {
            cell.setPhrase(PdfFonts.phrase("Reference #: ", boldFont));
            rInfoTable.addCell(cell);
            cell.setPhrase(PdfFonts.phrase(((ExcellerisOntarioHandler) handler).getAlternativePatientIdentifier(), font));
            rInfoTable.addCell(cell);
        }

        //Create client table
        float[] clientWidths = {2f, 3f};
        Phrase clientPhrase = new Phrase();
        PdfPTable clientTable = new PdfPTable(clientWidths);
        PdfFonts.addText(clientPhrase, "Requesting Client:  ", boldFont);
        PdfFonts.addText(clientPhrase, handler.getDocName(), font);
        cell.setPhrase(clientPhrase);
        clientTable.addCell(cell);

        clientPhrase = new Phrase();
        PdfFonts.addText(clientPhrase, "cc: Client:  ", boldFont);
        PdfFonts.addText(clientPhrase, handler.getCCDocs(), font);
        cell.setPhrase(clientPhrase);
        clientTable.addCell(cell);

        //Create header info table
        float[] tableWidths = {2f, 1f};
        PdfPTable table = new PdfPTable(tableWidths);
        if (multiID != null && multiID.length > 1) {
            cell = new PdfPCell(PdfFonts.phrase("Version: " + versionNum + " of " + multiID.length, boldFont));
            cell.setBackgroundColor(new Color(210, 212, 255));
            cell.setPadding(3);
            cell.setColspan(2);
            table.addCell(cell);
        }
        cell = new PdfPCell(PdfFonts.phrase("Detail Results: Patient Info", boldFont));
        cell.setBackgroundColor(new Color(210, 212, 255));
        cell.setPadding(3);
        table.addCell(cell);
        cell.setPhrase(PdfFonts.phrase("Results Info", boldFont));
        table.addCell(cell);

        // add the created tables to the document
        table = addTableToTable(table, pInfoTable, 1);
        table = addTableToTable(table, rInfoTable, 1);
        table = addTableToTable(table, clientTable, 2);

        String remark = patientRemark();
        if (!remark.isEmpty()) {
            Phrase remarkPhrase = PdfFonts.phrase("Remarks:\n", boldFont);
            PdfFonts.addText(remarkPhrase, remark, font);
            cell = new PdfPCell(remarkPhrase);
            cell.setPadding(5);
            cell.setColspan(2);
            table.addCell(cell);
        }

        table.setWidthPercentage(100);

        document.add(table);
    }

    /**
     * Since pdfPtable used in createInfotable() is not properly supported in RTF,
     * add the patient information to the RTF document using chunks and paragraphs
     */
    private void addRtfPatientInfo() throws DocumentException {
        Paragraph patientInfo = new Paragraph();

        Phrase clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Patient Name: ", boldFont));
        clientPhrase.add(new Chunk(handler.getPatientName() + "\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Home Phone: ", boldFont));
        clientPhrase.add(new Chunk(handler.getHomePhone() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Date of Birth: ", boldFont));
        clientPhrase.add(new Chunk(handler.getDOB() + "\t\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Work Phone: ", boldFont));
        clientPhrase.add(new Chunk(handler.getWorkPhone() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Age: ", boldFont));
        clientPhrase.add(new Chunk(handler.getAge() + "\t\t\t\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Sex: ", boldFont));
        clientPhrase.add(new Chunk(handler.getSex() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Health #: ", boldFont));
        clientPhrase.add(new Chunk(handler.getHealthNum() + "\t\t\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk(handler.getMsgType().equals("ExcellerisON") ? "Reported by: " : "Patient Location: ", boldFont));
        clientPhrase.add(new Chunk(handler.getPatientLocation() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Date of Service: ", boldFont));
        clientPhrase.add(new Chunk(handler.getServiceDate() + "\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Date Received: ", boldFont));
        clientPhrase.add(new Chunk(dateLabReceived + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Report Status: ", boldFont));
        clientPhrase.add(new Chunk((handler.getOrderStatus().equals("F") ? "Final" : (handler.getOrderStatus().equals("C") ? "Corrected" : "Preliminary")) + "\t\t\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Client Ref. #: ", boldFont));
        clientPhrase.add(new Chunk(handler.getClientRef() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Accession #: ", boldFont));
        clientPhrase.add(new Chunk(handler.getAccessionNum() + "\t\t\t\t\t", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("Requesting Client:  ", boldFont));
        clientPhrase.add(new Chunk(handler.getDocName() + "\n", font));
        patientInfo.add(clientPhrase);

        clientPhrase = new Phrase();
        clientPhrase.add(new Chunk("cc: Client:  ", boldFont));
        clientPhrase.add(new Chunk(handler.getCCDocs() + "\n", font));
        patientInfo.add(clientPhrase);

        String remark = patientRemark();
        if (!remark.isEmpty()) {
            clientPhrase = new Phrase();
            clientPhrase.add(new Chunk("Remarks: ", boldFont));
            clientPhrase.add(new Chunk(remark + "\n", font));
            patientInfo.add(clientPhrase);
        }
        patientInfo.add(new Chunk("\n", font));

        document.add(patientInfo);
    }

    /**
     * The laboratory's remark about the patient with its line breaks. For an OLIS report it holds the
     * consent notice, which everyone who reads the report has to see.
     */
    private String patientRemark() {
        return StringUtils.defaultString(handler.getNteForPID()).replaceAll("(?i)<br\\s*/?>", "\n").trim();
    }

    /*
     *  addTableToTable(PdfPTable main, PdfPTable add) adds the table 'add' as
     *  a cell spanning 'colspan' columns to the table main.
     */
    private PdfPTable addTableToTable(PdfPTable main, PdfPTable add, int colspan) {
        PdfPCell cell = new PdfPCell(add);
        cell.setPadding(3);
        cell.setColspan(colspan);
        main.addCell(cell);
        return main;
    }


    /*
     *  onEndPage is a page event that occurs when a page has finished being created.
     *  It is used to add header and footer information to each page.
     */
    public void onEndPage(PdfWriter writer, Document document) {
        try {

            Rectangle page = document.getPageSize();
            PdfContentByte cb = writer.getDirectContent();
            int pageNum = document.getPageNumber();
            float width = page.getWidth();
            float height = page.getHeight();

            if (pageNum > 1){
				//add patient name header for every page but the first.
				String pageIdentifier = getPageIdentifier();
                // The identifier names the patient; draw it through a phrase so characters the
                // base font lacks fall back to the bundled faces instead of vanishing (#5046).
                PdfFonts.showTextAligned(cb, Element.ALIGN_RIGHT, pageIdentifier, new Font(bf, 8), 575, height - 30, 0);

            }


            // throw any exceptions
        } catch (Exception e) {
            throw new ExceptionConverter(e);
        }
    }

	// FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
	@SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
	private String getPageIdentifier() {
		if (handler.getMsgType().equals("ExcellerisON")) {
			if (!handler.getHealthNum().isEmpty()) {
				return handler.getPatientName() + " " + handler.getHealthNum();
			} else if (!handler.getHealthNum().equalsIgnoreCase("UNKNOWN")) {
				return handler.getPatientName() + " " + handler.getDOB();
			}
		}
		return handler.getPatientName();
	}

	public boolean isUnstructuredDoc() {
		return isUnstructuredDoc;
	}

    public void setUnstructuredDoc(boolean isUnstructuredDoc) {
        this.isUnstructuredDoc = isUnstructuredDoc;
    }

    public OutputStream getOs() {
        return os;
    }

    public void setOs(OutputStream os) {
        this.os = os;
    }

    public void closeOs() throws IOException {
        if (this.os != null) {
            flushOs();
            os.close();
        }
    }

    private void flushOs() throws IOException {
        if (this.os != null) {
            os.flush();
        }
    }

    /**
     * The printed result of an OBX: for an ED OBX {@link #embeddedDocumentResult}, otherwise
     * {@link MessageHandler#getOBXResult(int, int)}. May contain {@code <br />} markers.
     */
    String resultText(MessageHandler handler, int j, int k) {
        if (handler.isOBXEmbeddedDocument(j, k)) {
            return embeddedDocumentResult(handler, j, k);
        }
        String result = handler.getOBXResult(j, k);
        return result == null ? "" : result;
    }

    /**
     * What prints for an ED OBX of any lab type, classified and decoded by
     * {@link EmbeddedLabDocumentLoader} exactly as the lab views and the download endpoint do: a
     * PDF is queued for {@link #addEmbeddedDocuments} and noted in the cell; declared text prints
     * as {@link MessageHandler#getOBXEmbeddedDocumentText(int, int)} (with the Excelleris OBX-4
     * label); anything else prints a note instead of encoded bytes. Like the download endpoint no
     * size limit applies: the payload is already in memory with the message.
     *
     * @return the cell text, possibly with {@code <br />} markers; never {@code null}
     */
    String embeddedDocumentResult(MessageHandler handler, int j, int k) {
        EmbeddedLabDocumentLoader.Document embedded = EmbeddedLabDocumentLoader.load(handler, j, k, 0);
        switch (embedded.status()) {
            case PDF:
                embeddedDocumentsToAppend.add(embedded.bytes());
                return APPENDED_PDF_NOTE;
            case TEXT:
                if (handler instanceof ExcellerisOntarioHandler excelleris && !excelleris.getOBXSubId(j, k).isEmpty()) {
                    return excelleris.getOBXSubIdWithEmbeddedDocumentText(j, k);
                }
                return handler.getOBXEmbeddedDocumentText(j, k);
            case EMPTY:
                return "";
            default:
                return NOT_PRINTABLE_NOTE;
        }
    }

    /** The number of PDFs queued for {@link #addEmbeddedDocuments}; for tests. */
    int embeddedDocumentCount() {
        return embeddedDocumentsToAppend.size();
    }

    public MessageHandler getHandler() {
        return handler;
    }

    public void setHandler(MessageHandler handler) {
        this.handler = handler;
    }

    public List<MessageHandler> getHandlers() {
        return handlers;
    }

    public void setHandlers(List<MessageHandler> handlers) {
        this.handlers = handlers;
    }

}
