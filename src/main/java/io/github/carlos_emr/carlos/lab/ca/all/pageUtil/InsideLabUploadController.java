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
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.logging.log4j.CloseableThreadContext;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.FirstUpload;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.TestUploaderViewModel.UploadedFileRow;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Outcome;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Result;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The page "HL7 Lab Upload", on which staff bring in the files of a laboratory. Programs of laboratories send files to
 * it as well.
 */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class InsideLabUploadController {

    static final String UPLOAD_REFERENCE_HEADER = "X-Carlos-Lab-Upload-Reference";
    static final String UPLOAD_LOG_CONTEXT = "labUploadReference";

    private static final String PAGE = "lab/CA/ALL/testUploader";
    private static final List<String> LAB_TYPES = Arrays.stream(LabType.values()).map(Enum::name).toList();

    private final LabFileImportService labFiles;

    public InsideLabUploadController(LabFileImportService labFiles) {
        this.labFiles = labFiles;
    }

    /** What the page tells about a file; the note is {@code null} if the outcome says everything. */
    public record UploadedFile(String name, Outcome outcome, String note) {
    }

    @GetMapping("/lab/CA/ALL/ViewInsideLabUpload")
    public String show(PageMessages messages, Model model) {
        model.addAttribute("page", viewModel(List.of(), messages));
        return PAGE;
    }

    /**
     * Reads in every file on its own. The answer and the log lines of an upload carry the same reference, so that a
     * failure can be found.
     */
    @PostMapping("/lab/CA/ALL/insideLabUpload")
    public String upload(@ModelAttribute InsideLabUploadForm form, LoggedInInfo user, PageMessages messages,
            Model model,
                         HttpServletRequest request, HttpServletResponse response) {
        if (form.importFiles() == null) {
            messages.addErrorText("No files were uploaded");
            model.addAttribute("page", viewModel(List.of(), messages));
            return PAGE;
        }
        String type = form.listedType();
        if (type == null && form.otherType() != null) {
            type = labFiles.findType(form.otherType()).orElse(null);
            if (type == null) {
                messages.addError("lab.ca.all.testUploader.unknownOtherLabType");
                model.addAttribute("page", viewModel(List.of(), messages));
                return PAGE;
            }
        }
        try {
            form.importFiles().forEach(file -> PathValidationUtils.validateStrictFileName(file.getOriginalFilename()));
        } catch (FileValidationException refused) {
            messages.addErrorText(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            model.addAttribute("page", viewModel(List.of(), messages));
            return PAGE;
        }

        String reference = RequestNumber.current();
        response.setHeader(UPLOAD_REFERENCE_HEADER, reference);
        List<UploadedFile> uploaded = new ArrayList<>();
        try (var _ = CloseableThreadContext.put(UPLOAD_LOG_CONTEXT, reference)) {
            for (MultipartFile file : form.importFiles()) {
                String name = PathValidationUtils.validateStrictFileName(file.getOriginalFilename());
                Result result = labFiles.importFile(file, name, type, user, request.getRemoteAddr());
                uploaded.add(new UploadedFile(name, result.outcome(), note(result, messages)));
            }
        }
        model.addAttribute("page", viewModel(uploaded, messages));
        return PAGE;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, Model model) {
        messages.addErrors(refused);
        model.addAttribute("page", viewModel(List.of(), messages));
        return PAGE;
    }

    private static TestUploaderViewModel viewModel(List<UploadedFile> uploaded, PageMessages messages) {
        List<UploadedFileRow> rows = uploaded.stream()
                .map(file -> new UploadedFileRow(
                        file.name(),
                        file.outcome() == null ? "" : file.outcome().name(),
                        file.note() == null ? "" : file.note()))
                .toList();
        String notAppliedText = messages.text("lab.ca.all.testUploader.notApplied");
        return new TestUploaderViewModel(LAB_TYPES, rows, new TestUploaderViewModel.Settings(notAppliedText, rows));
    }

    private static String note(Result result, PageMessages messages) {
        return switch (result.outcome()) {
            case NOT_APPLIED -> messages.text("lab.ca.all.testUploader.notAppliedPatientNotOnFile");
            case EXISTS -> result.first() == null ? null : firstUploadNote(result.first(), messages);
            default -> result.reason();
        };
    }

    /** With the type, staff can see that they had chosen a wrong one the first time. */
    private static String firstUploadNote(FirstUpload first, PageMessages messages) {
        String date = UtilDateUtilities.DateToString(first.uploadedOn(), "yyyy-MM-dd HH:mm");
        return first.labType() == null ? messages.text("lab.ca.all.testUploader.firstUploadedOnDate", date)
                : messages.text("lab.ca.all.testUploader.firstUploadedAsTypeOnDate", first.labType(), date);
    }
}
