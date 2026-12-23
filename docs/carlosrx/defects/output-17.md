# Rx: In multi-site clinics the remembered address is a list position, so another site can be printed

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
In a clinic with several sites, the print window remembers the address the user chose last. It remembers only the position in the list, for example "the second one". The list belongs to the prescriber of the prescription. When the user then opens a prescription of a colleague who works at other sites, the second site of the colleague is chosen. The prescription goes out with the address and phone number of a site that nobody chose.

## Steps to reproduce
Use a multi-site test clinic.
1. Prescriber A works at the sites North and South, prescriber B at South and West.
2. As A, open the print window of one of your own prescriptions and choose the address South.
3. In the same session, reprint a prescription of B for a FAKE patient without an appointment at one of these sites today.

## Expected
South is chosen, because B works there too. If B did not work at South, the window would start with B's first site, as it does when nothing is remembered.

## Actual
West is chosen, the second entry in the list of B. (Read in the code, not run.)

## Cause
- The page stores the position of the option in the session: [ViewScript2.jsp 627-637](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L627-L637), [setDefaultAddr.jsp 35-36](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/setDefaultAddr.jsp#L35-L36).
- The list is made for the prescriber of the prescription: [ViewScript2.jsp 243-260](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L243-L260).
- The stored position is then used in this other list: [ViewScript2.jsp 1670-1677](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1670-L1677).

## Acceptance criteria
- [ ] The session remembers the site itself (its number), not its position. It is used only when the prescriber of the prescription has this site.
- [ ] Without a match, the site of the patient's visit today is used, as now, and otherwise the first site of the prescriber.
- [ ] Clinics that list satellite addresses in the properties file keep working.
- [ ] `scripts/rx-preview-visit-site-isolation-playwright-checks.js` gets a case with two prescribers whose lists of sites differ.

## Context
- Read in the code of `release/2026.08` at `32c5f4f151`, not run: it needs a clinic setting for several sites.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #4673 (closed; its browser check, named above, covers a site taken over from another patient's visit, but only with one prescriber).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the site is stored with the prescription by its number, and every output reads it from there.
