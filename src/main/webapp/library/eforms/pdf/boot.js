// SPDX-License-Identifier: GPL-3.0-or-later
// Bootstrap the PDF editor module from the explicit host adapter built by visualEformEditor.jsp.
import { initPdfEditor } from './editor.js';

if (typeof window.buildPdfEditorHost === 'function') {
    window.pdfEditor = initPdfEditor(window.buildPdfEditorHost());
}
