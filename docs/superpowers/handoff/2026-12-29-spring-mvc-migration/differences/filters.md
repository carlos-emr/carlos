# filters: HttpMethodGuardFilter goes

Form of `differences.md`. "Before" is the state with the filter. The filter looked only at GET and HEAD, and it stood before the sign-in.

- filters-1 Every address that takes only POST, asked with GET or HEAD without a session. A page gets the sign-in page, a script or a download 401, as for every other address. Before 405, if the address or the value of `method` had one of
  the words of the filter (add, save, delete …), and the sign-in page for the rest. With a session nothing changes: 405 with `Allow: POST` and the general error page.
  Test: `WriteAddressUnitTest` (all addresses, with a session), `scripts/mutator-get-rejection-live-playwright-checks.js`. Recordings: anonymous GET of write addresses, if a story has one.
- filters-2 Addresses that only read, asked with a parameter whose value looked like a write. They answer. Before 405. `/issueAdmin?method=cancel`, `/admin/ManageSites?method=update`, `/admin/GroupNoAcl?method=save`,
  `/encounter/MeasurementData?method=save…`, `/encounter/oscarConsultationRequest/ConsultationFormFax?method=cancel`, and below `/rx/` and `/carlosrx/`: `copyFavorite`, `copyFavorite2`, `managePharmacy`, `managePharmacy2`,
  `UpdateScript`, `WriteScript`, `writeScript`, `search`, `stash`, `rxStashDelete`, `prescribing`. `/mcedt/download?method=cancel`, a dead operation, gives 500, as its POST does. None of the others reads the parameter `method`, and no page sends one of these requests, so no user meets this. `/Pregnancy` with such a value: 400.
- filters-3 A GET for an address that does not exist, with one of these words in its last part. 404 with a session, the sign-in page without. Before 405. The same for the names of JSP files that the filter knew: these files are below `WEB-INF` or
  gone, and no address leads to one. Also for a real address in other capital letters (`/tickler/ADDTICKLER`).
- filters-4 (administrators) The log has no line "Blocked GET request on mutator endpoint …" any more. A 405 leaves no line of its own.
- filters-5 (administrators) A GET that another web site sends to a write address, as a picture for example, gets 403, and a write address of BC billing outside British Columbia 404: both come before the 405. Before 405.

## Found, not changed

- `/mcedt/upload`: GET copies new claim files from the billing folder into the outbox. This is the purpose of the page (`tables/integration-operations.tsv`).

## Nothing reaches it

- `/closenreload` (`ViewPublicPageController.closenreload`): takes only GET, and the filter refused each GET because of the word "close". No page asks for it; the JSP is shown by other handlers. The handler can go.

## Addresses that go

None by this change.
