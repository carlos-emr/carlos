# rx-2: messages, ticklers, preventions, vaccine catalogue, review of telephone numbers

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- rx-2-1 Administration of the messenger (`MessengerGroup`, page `messenger/config/MessengerAdmin.jsp`). `/messenger` is the page and nothing else; each change has its own address: `/messenger/AddMember`,
  `/messenger/RemoveMember` (out of every group), `/messenger/RemoveGroupMember`, `/messenger/CreateGroup`, `/messenger/RenameGroup`, `/messenger/DeleteGroup`.
  - `method=remove` was three operations told apart by which field was missing: a lost `member` deleted the group, a lost `group` took the provider out of all groups. Now each of the three needs its fields, otherwise 400 and nothing changes.
  - Invalid input (no provider number, no such group, unusable name) is 400 as before, with the general error page instead of `{"success":false,"reason":"invalid"}`. The page shows its own text for any failure and never read the reason.
    The answers 200 for an added member and 409 (`duplicate`, `children`) keep their JSON. The header `X-Content-Type-Options` comes from the web server alone.
  - Renaming a group (`AddGroup` with `type2=2`, no button leads there): before the page was drawn without its lists of groups and contacts, now a redirect to `/messenger`. The fields are `group` and `groupName`, before `parentID`, `groupName` and `type2`.
    The new name and the address book of the clinic are written in one transaction; before the name stayed when the address book failed.
  - Creating a group through `AddGroup` (`type2=1`) also wrote the address book; `CreateGroup` does not, as `method=create` did not. Nothing reads the stored address book (see below).
  Tests: `MessengerGroupControllerUnitTest`, `MessengerGroupManagerMembershipUnitTest`, `scripts/messenger-group-admin-playwright-checks.js`. Recordings: the old forms are refused.

## Found, not changed

- `ContactIdentifier.setCompositeId(String)` loses the clinic location of an identifier with four parts. The administration page reads its identifiers itself and is not affected.
- Deleting a group asks no question first; the comment at the head of `MessengerAdmin.jsp` promised one and is corrected.

## Nothing reaches it

- `/messenger/RenameGroup`: the page has no button for it.
- `MessengerGroupManager.replaceGroupMembers`, `messenger/config/data/MsgMessengerGroupData`.
- `messenger/data/MsgAddressBook`, the only reader of the address book that `MsgAddressBookMaker` writes.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/messenger/AddGroup` | created (`type2=1`) or renamed (`type2=2`) a group | no page | `/messenger/CreateGroup`, `/messenger/RenameGroup` | #7034 names the address; its acceptance test has to use the new ones |
