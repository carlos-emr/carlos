# messenger: writing a message, items of a chart

Form of `differences.md`. "Before" is the Struts version unless something else is said.

- messenger-1 Writing a message (`MessageCompose`, `MessageDeliveryService`, `ComposedMessageService`).
  - A recipient whose id cannot be read, such as `1-x` or `5-`: before 500. Now it counts as a recipient who was not reached: the message goes to the others and the page after sending says that somebody did not get it, or, when nobody
    is left, the form comes back with "No valid recipients selected". The same holds for messages that an eForm or the dashboard sends.
  - The compose page and "Clear" as the first thing of the messenger that is opened after signing in: before the sign-in page or the mailbox. Now they work, as reading a message does (rx-4).
  - A message sent without a messenger session, or with the session of another user: before 403. Now it goes out in the name of the signed-in user.
  - A message from CARLOS itself is stored with its recipients or not at all.
  - A failure after sending (link to the patient, archiving) is logged with its type and place, before with its text.
  Tests: `MessageComposeControllerUnitTest`, `SentMessageReceiptUnitTest`, `MessageDeliveryServiceUnitTest`, `MessageDeliveryTransactionIntegrationTest`, `MessagingManagerUnitTest`.
- messenger-2 Items of a chart that go out with a message (`ChartItemSelection`, `MsgSendDocument`).
  - What was wrong: an item that was not ticked went out as well if its number was the end of the number of a ticked one: item 1 with item 11, item 2 with 12 or 32. What is right now: exactly the ticked items, and those that cannot be left out.
  - Of several tables in a row without a ticked item, every other one stayed in the message, empty. Now each of them is left out.
  - "Save attachments" of a message without a messenger session: before the mailbox and nothing saved. Now the items are saved.
  Tests: `MsgSendDocumentUnitTest`, `DocumentTransferControllerUnitTest`, `MessageAttachmentControllerUnitTest`.
