# demographic: patients, exports, programs, reports, diagnosis registry, dashboards

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- demographic-1 `/oscarResearch/oscarDxResearch/dxResearchLoadAssociations` (associations of issues with diagnoses of the registry), upload of a list. The stored list stays when "Replace" is chosen and the file brings no usable
  association, and when a row cannot be stored half way: before, the list was emptied first and row by row, so it was gone or half there. Without a file the page says so; before, a failure. The operations have
  addresses of their own; `method` at the old address is refused with 400. "Add an association" (`method=addAssociation`) is gone: no page ever sent it.
  Addresses: `/oscarResearch/oscarDxResearch/dxResearch{List,Export,Upload,Rebuild,Clear}Associations`. Test: `DxAssociationServiceUnitTest`, `DxAssociationsUploadJspIntegrationTest`, `DxAssociationsControllerUnitTest`.
- demographic-2 `/oscarResearch/oscarDxResearch/setupDxResearch`, `/oscarResearch/dxresearch/setupDxResearch`, `/oscarResearch/oscarDxResearch/dxResearch`, `…/dxResearchUpdate` (registry of a patient). A patient or provider number that
  cannot be read is 400 (before, an error page with status 200, or 500), a quick list that does not exist 404. After a code that does not exist the page has no heading with the name of the quick list. The redirects carry
  no empty `quickList=` or `providerNo=`; without a provider the page is for the user. An entry, the precision of its start date and its audit row are stored together or not at all.
  Test: `DxResearchControllerTest`, `DxRegistryServiceUnitTest`, `DxRegistryStartDateIntegrationTest`, `DxResearchJspIntegrationTest`.
- demographic-3 `/oscarResearch/oscarDxResearch/dxResearchUpdateQuickList` (editor of the quick lists) is gone; "Add" and "Remove" have an address each. A typed code is looked up letter for letter: before, `%` or `25_` was
  accepted when any code fitted the pattern, and stored as it was typed. Enter in a field for a code adds, before it did nothing. A name that is empty, longer than 100 characters or has a control character is 400; after a
  code that does not exist the page shows the list, before it came without its lines.
  Addresses: `/oscarResearch/oscarDxResearch/dxResearch{Add,Remove}QuickListItems`. Test: `DxQuickListControllerUnitTest`, `DxResearchQuickListInputUnitTest`, `Icd9DaoIntegrationTest`.
