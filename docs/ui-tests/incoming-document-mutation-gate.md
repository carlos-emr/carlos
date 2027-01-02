# Changes of incoming documents

Issue #3776: a link could turn, delete or extract pages of a queued document, and a user who may only read documents
could do the same.

`/documentManager/ViewIncomingDocs` shows a queue. It needs `_edoc` read, answers GET and POST, and changes no document.
A POST stores the queue, the view and the entry mode that the user has just chosen; a GET stores nothing.

Each change has an address of its own, answers only POST and needs `_edoc` write as well as `_edoc` read and the right
to use the queue:

| Address | Change |
| --- | --- |
| `/documentManager/IncomingDocsRotatePage` | turns one page by `degrees` (90, 180 or -90) |
| `/documentManager/IncomingDocsRotateAllPages` | turns all pages by `degrees` |
| `/documentManager/IncomingDocsDeletePage` | removes one page |
| `/documentManager/IncomingDocsDeletePdf` | takes the document out of the queue |
| `/documentManager/IncomingDocsExtractPages` | leaves the pages of a range in the queue as a document of their own |

A GET is answered with 405 and `Allow: POST`, a missing right with 403, an unknown angle or place with 400. A change of
a document that has changed since the user saw it is answered with 409 and changes nothing. While all places to read a
PDF are taken, the answer is a page that sends the same change again to the same address.

`IncomingDocumentsControllerUnitTest` makes every change on a real PDF.
`scripts/incoming-pdf-extraction-playwright-checks.js` checks the refusals and the changes in a browser.
