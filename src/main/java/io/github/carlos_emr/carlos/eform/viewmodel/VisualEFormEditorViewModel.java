/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.Locale;

import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Immutable page model for {@code eform/visualEformEditor.jsp}.
 *
 * @param initialFid       int validated template id to pre-load, or {@code 0} for a blank editor
 * @param pdfImportEnabled boolean whether PDF import tools are enabled
 * @param pdfPageDate      String current PDF page date stamp when PDF import is enabled, or empty string
 * @param settings         Settings JSON-serialized configuration and localized texts for the editor script
 * @since 2027-01-01
 */
public record VisualEFormEditorViewModel(
        int initialFid,
        boolean pdfImportEnabled,
        String pdfPageDate,
        Settings settings) {

    /**
     * Configuration and localized text bundle passed to {@code /js/eform/visualEformEditor.js}.
     *
     * @param contextPath     String servlet context path
     * @param measurementsUrl String URL for scraping measurement types
     * @param dbTagsUrl       String URL for the database tag reference popup
     * @param initialFid      int validated template id to pre-load, or {@code 0}
     * @param i18n            I18n localized editor labels, tooltips, dialogs, and alerts
     */
    public record Settings(
            String contextPath,
            String measurementsUrl,
            String dbTagsUrl,
            int initialFid,
            I18n i18n) {
    }

    /**
     * Localized UI messages consumed by the Visual eForm Editor script.
     */
    public record I18n(
            String alertTitle,
            String noMessage,
            String buttonOk,
            String buttonCancel,
            String buttonClose,
            String buttonDelete,
            String buttonClear,
            String buttonAddPage,
            String buttonRemovePage,
            String buttonSubmit,
            String buttonPrint,
            String buttonPrintAndSubmit,
            String buttonViewSource,
            String buttonDownload,
            String buttonPrintPreview,
            String buttonLoadEForm,
            String buttonAttachFunction,
            String buttonAllNo,
            String buttonGroupYellowRadios,
            String buttonResetYellowRadios,
            String buttonGroupNoRadios,
            String buttonGroupCompleted,
            String buttonLinkOrangeBoxes,
            String buttonResetOrangeBoxes,
            String labelSubject,
            String labelSelectEForm,
            String labelSelectBgImage,
            String labelWidth,
            String labelHeight,
            String labelPageDimensions,
            String labelCustomTitle,
            String labelLinkTo,
            String labelTemplateSize,
            String labelTemplateWidth,
            String labelTemplateHeight,
            String labelPreCheck,
            String labelAllNoFunction,
            String labelPreCheckByGender,
            String labelCheckWhen,
            String labelAddFunction,
            String labelAddSideBar,
            String labelShowRulerMarks,
            String labelEnableSnapGuides,
            String labelTextBorders,
            String labelXboxBorders,
            String labelEformName,
            String labelIncludeFaxControls,
            String labelDefaultFaxNo,
            String labelIncludeSetTickler,
            String labelStandAloneTesting,
            String labelTriggeringEvent,
            String labelFunctionParams,
            String headingLoadEForm,
            String headingPageSetup,
            String headingFormBuilding,
            String headingFormStylization,
            String headingFinalize,
            String tabCheckbox,
            String tabTextBox,
            String tabLabel,
            String tabShapes,
            String tabImages,
            String tabSignature,
            String optPortrait,
            String optLandscape,
            String optCustom,
            String optAlwaysVisible,
            String optInvisibleOnPrint,
            String optAlwaysInvisible,
            String tooltipDragActivate,
            String tooltipXBoxActivate,
            String tooltipRadioBoxActivate,
            String tooltipButtonFrameActivate,
            String tooltipNotInUse,
            String dialogAttachNewFunction,
            String dialogFunctionParticularsPrefix,
            String dialogFunctionParticularsSuffix,
            String dialogConfirmPageRemoval,
            String dialogConfirmPageRemovalMsg,
            String dialogSaveAsNewEform,
            String dialogUpdateEform,
            String alertSaveSuccessful,
            String alertSaveFailure,
            String alertLoadFailure,
            String alertConvertedForm,
            String alertLoadPending,
            String alertOnlyOneMasterBox,
            String alertSelectMasterCheckbox,
            String alertWouldSubmitEform,
            String alertActLikeCheckbox,
            String alertBrowserNotSupported,
            String confirmRadioboxGrouping,
            String confirmUnsavedChanges,
            String helpAltResize,
            String helpShiftAspectRatio,
            String helpCtrlCVCopy,
            String noteCustomScripts,
            String textTextBox,
            String textCheckbox,
            String textTrash,
            String textAddWetSignature,
            String textControls,
            String textGuideOptions) {
    }

    /**
     * Assembles a view model for the Visual eForm Editor page.
     *
     * @param initialFid       int validated template id to pre-load, or {@code 0}
     * @param pdfImportEnabled boolean whether PDF import tools are enabled
     * @param pdfPageDate      String current PDF page date stamp, or {@code null}
     * @param contextPath      String servlet context path
     * @param locale           Locale resolved bundle locale
     * @return VisualEFormEditorViewModel immutable page model
     */
    public static VisualEFormEditorViewModel of(
            int initialFid,
            boolean pdfImportEnabled,
            String pdfPageDate,
            String contextPath,
            Locale locale) {
        String ctx = contextPath == null ? "" : contextPath;
        Locale resolved = locale == null ? Locale.ENGLISH : locale;
        I18n i18n = new I18n(
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.alertTitle"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.noMessage"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.ok"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.cancel"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.close"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.delete"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.clear"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.addPage"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.removePage"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.submit"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.print"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.printAndSubmit"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.viewEformSource"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.downloadAsFile"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.printPreview"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.loadSelectedEForm"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.attachFunction"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.allNo"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.groupYellowRadios"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.resetYellowRadios"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.groupNoRadioButtons"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.groupCompletedStartNew"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.linkOrangeBoxes"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.button.resetOrangeBoxes"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.subject"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.selectEForm"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.selectBackgroundImage"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.width"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.height"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.pageDimensions"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.customTitle"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.linkTo"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.templateSize"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.templateWidth"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.templateHeight"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.preCheck"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.allNoFunction"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.preCheckByGender"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.checkWhen"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.addFunction"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.addSideBar"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.showRulerMarks"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.enableSnapGuides"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.textBorders"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.xboxBorders"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.eformName"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.includeFaxControls"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.defaultFaxNo"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.includeSetTickler"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.standAloneTesting"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.triggeringEventName"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.label.functionParameters"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.heading.loadExistingEForm"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.heading.pageSetup"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.heading.formBuilding"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.heading.formStylization"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.heading.finalize"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.checkbox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.textBox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.label"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.shapes"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.images"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tab.signature"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.portrait"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.landscape"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.custom"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.alwaysVisible"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.invisibleOnPrint"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.option.alwaysInvisible"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tooltip.dragActivate"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tooltip.xBoxActivate"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tooltip.radioBoxActivate"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tooltip.buttonFrameActivate"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.tooltip.notInUse"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.attachNewFunction"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.functionParticularsPrefix"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.functionParticularsSuffix"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.confirmPageRemoval"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.confirmPageRemovalMessage"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.saveAsNewEform"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.dialog.updateEform"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.saveSuccessful"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.saveFailure"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.loadFailure"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.convertedForm"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.loadPending"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.onlyOneMasterBox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.selectMasterCheckbox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.wouldSubmitEform"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.actLikeCheckbox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.alert.browserNotSupported"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.confirm.completedRadioboxGrouping"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.confirm.unsavedChanges"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.help.altDraggableResize"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.help.shiftAspectRatio"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.help.ctrlCVCopy"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.note.customScriptsNotPreserved"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.textBox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.checkbox"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.trash"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.addWetSignature"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.controls"),
                LocaleUtils.getMessage(resolved, "eform.visual.editor.text.guideOptions"));
        Settings settings = new Settings(
                ctx,
                ctx + "/encounter/oscarMeasurements/SetupDisplayMeasurementTypes",
                ctx + "/eform/Eform_dbtags",
                initialFid,
                i18n);
        return new VisualEFormEditorViewModel(
                initialFid,
                pdfImportEnabled,
                pdfPageDate == null ? "" : pdfPageDate,
                settings);
    }
}
