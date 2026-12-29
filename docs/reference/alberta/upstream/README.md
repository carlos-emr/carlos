# Alberta source references for reviewers

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

Keep this branch separate from independent implementation work. These are unmodified
production source files for comparing Alberta features and the shared paths that
read, route or present them. They form an incomplete reference collection. Do not
compile, deploy or serve this directory. This index alone is CC BY 4.0.

Each listed file retains its own copyright notice and explicit GPL-2.0-or-later
grant. See the [GPL version 2 text](../../../../COPYING.md). No change of license
is implied. Review dependencies and any incorporated third-party material before
reuse. The later-version option permits choosing GPLv3 for combination under the
GPLv3 and AGPLv3 section 13 provisions. It does not relicense the files as AGPL.

Selection covers dedicated Alberta handlers, billing lookups, Netcare configuration
and selected shared workflows. Exclusions include version-2-only and unmarked files,
test fixtures, deployment configuration, database seeds and bundled code lists.
Juno snapshots retain separate paths even where content is identical.

See the [review index](review.md) for requirement families and exclusions.

Each path is relative to the named revision. The SHA-256 column covers the exact
file bytes, including the original whitespace and notices.

## oscarpro

[b8950a3b4d7704002933d229eca58af7064e47bc](https://bitbucket.org/oscaremr/oscarpro/src/b8950a3b4d7704002933d229eca58af7064e47bc/) · 17 files

| Upstream path | SHA-256 |
| --- | --- |
| [src/main/java/org/oscarehr/common/dao/Hl7TextInfoDao.java](oscarpro/src/main/java/org/oscarehr/common/dao/Hl7TextInfoDao.java) | `db7271cf5837ef39c871db15257ea73292fb82194bfcf9e4b7e6f0e90799d6c1` |
| [src/main/java/org/oscarehr/integration/born/ONAREnhancedFormToXML.java](oscarpro/src/main/java/org/oscarehr/integration/born/ONAREnhancedFormToXML.java) | `048c678793719474464d36a8a1024a6fc3512569526f3f0d56973b285a9b544d` |
| [src/main/java/org/oscarehr/ws/LabUploadWs.java](oscarpro/src/main/java/org/oscarehr/ws/LabUploadWs.java) | `10b41d2497396e432935649cbe431acb321aedc2afd3a3a9556e2aae1907467a` |
| [src/main/java/oscar/oscarBilling/ca/bc/MSP/CheckBillingData.java](oscarpro/src/main/java/oscar/oscarBilling/ca/bc/MSP/CheckBillingData.java) | `b4cdb0ea7fd5f23451a989f36e2f9e3f5962b8b176176739938144e9a016e504` |
| [src/main/java/oscar/oscarBilling/ca/on/OHIP/ExtractBean.java](oscarpro/src/main/java/oscar/oscarBilling/ca/on/OHIP/ExtractBean.java) | `f8540dc07aa1fdc8316acdc51657164475c7ea528ef09da06329c0b4b4d11355` |
| [src/main/java/oscar/oscarDemographic/data/ProvinceNames.java](oscarpro/src/main/java/oscar/oscarDemographic/data/ProvinceNames.java) | `29f21bb8b172b5e74221493cfef28a24e61eb13c0b88a7dd2e859b67ae90f126` |
| [src/main/java/oscar/oscarDemographic/pageUtil/Util.java](oscarpro/src/main/java/oscar/oscarDemographic/pageUtil/Util.java) | `e544995386c9e7894f631328c20bcd8c3f36da33575bec5a252ddec263788ddf` |
| [src/main/java/oscar/oscarLab/FileUploadCheck.java](oscarpro/src/main/java/oscar/oscarLab/FileUploadCheck.java) | `d329cb79ea0cbc0c249aae57e6acfe35688120224434ab4d983020d52e4bbd0b` |
| [src/main/java/oscar/oscarLab/ca/all/Hl7textResultsData.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/Hl7textResultsData.java) | `61dd8a929e34dcc2a4e8b8bde3ae69102330295208a71b436580a88ba40ca905` |
| [src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java) | `bd1a98c9c3a6e3f6c1f2f4d6323e2a1c026be9e893f2f08c5e843ebc8af47062` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/CLSHandler.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/parsers/CLSHandler.java) | `8bd2889fa444596a24d8b49126c51142bf64fc33d81bbf920dca1473069514a8` |
| [src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java) | `56911683edb85fc841be2b000419b98372e936be26033d4132a65c1ba4edfbbc` |
| [src/main/java/oscar/oscarLab/ca/all/upload/handlers/CLSHandler.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/upload/handlers/CLSHandler.java) | `5031d862015283f2a60e4dddfaab2935c197a444daf2e29aa3966b79398fb3ca` |
| [src/main/java/oscar/oscarLab/ca/all/util/Utilities.java](oscarpro/src/main/java/oscar/oscarLab/ca/all/util/Utilities.java) | `a63a1e9fdab1d3dad90759f939775d068bb5570e3b55f84aca7c3a40cf612298` |
| [src/main/webapp/demographic/demographicaddarecordhtm.jsp](oscarpro/src/main/webapp/demographic/demographicaddarecordhtm.jsp) | `21528227330004e617e598a136ac074dcb06f8fe029dfc18345b2b85fc27a23a` |
| [src/main/webapp/lab/CA/ALL/labDisplay.jsp](oscarpro/src/main/webapp/lab/CA/ALL/labDisplay.jsp) | `d9155b6894b15db1f30d9ba12e49dc6494eb4c8f3e827969b6148c06e391fc73` |
| [src/main/webapp/lab/CA/ALL/testUploader.jsp](oscarpro/src/main/webapp/lab/CA/ALL/testUploader.jsp) | `5bfb608d4eb1ac52bb7dc57d05b8d9efc91c6f9be686b01337fc3b21dff76cb8` |

## juno

[27f985436f2f210c293587e4666e759ace6bd539](https://github.com/junoemr/junoemr/tree/27f985436f2f210c293587e4666e759ace6bd539/) · 75 files

| Upstream path | SHA-256 |
| --- | --- |
| [src/main/frontend/src/admin/integration/editProviderPage/editProviderAdmin.jsp](juno/src/main/frontend/src/admin/integration/editProviderPage/editProviderAdmin.jsp) | `37b70778128d79bf40538a102ede08dd590a2c4ce77f3f10fb8f4368c3b37f61` |
| [src/main/frontend/src/admin/integration/editProviderPage/editProviderAdminComponent.js](juno/src/main/frontend/src/admin/integration/editProviderPage/editProviderAdminComponent.js) | `15091e5cef799e65938e7ea6ef5dd4c7ee53c4ea58872e661cf214b49fefe7e1` |
| [src/main/frontend/src/common/services/billingService.js](juno/src/main/frontend/src/common/services/billingService.js) | `ad121d4121c9433bdccb7d25b1957168f8ea420ae0ca160443f9106140aa38cf` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java](juno/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java) | `42fe8aeb519bc3044200f568d859cf3edfdcebd2b59efc91f157bbabae2a3d3c` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFunctionalCenterDao.java](juno/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFunctionalCenterDao.java) | `b4fe7517593de9cb9cf6c2e88542549e28e3ea9737f1450e3fc9668126c55460` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaSkillCodeDao.java](juno/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaSkillCodeDao.java) | `8fad3fd058405a913de3b7f46488ee65b1f2b0b16456ef1177a14b2f5ccfeca3` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFacility.java](juno/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFacility.java) | `83165f68f0ba334798a7ec8c5762e72e2cb209b03532ce6b1d991b018178c94e` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFunctionalCenter.java](juno/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFunctionalCenter.java) | `6413816f4de3036539e8c0e4084ec186bd9092b5784839b77cb8fcb673c2e31b` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaSkillCode.java](juno/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaSkillCode.java) | `baf8a28bba772b0ee7db5a308756a504715bfd5ad1fdd9f134b2664d90b75257` |
| [src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java](juno/src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java) | `d2173d81ca52de453b599e884cd1d4dfcb917e5eb4f6d7f2ec5b214b04c6614d` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORM_002.java](juno/src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORM_002.java) | `03c00c66e4673c16eef23579ba67e313e4ff925bd7809e1b487e552fb2a32c2d` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORU_R01.java](juno/src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORU_R01.java) | `3bd14cdb5dc3939dd44883114d75752e4000e74da776e307b2fa218180e0edec` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v251/message/ORU_R01.java](juno/src/main/java/org/oscarehr/common/hl7/AHS/model/v251/message/ORU_R01.java) | `0be76aba0977d67c5554e8d27c1d112605c4337bd1afd378fa4f6e4f7a0e3d51` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v251/segment/ZBR.java](juno/src/main/java/org/oscarehr/common/hl7/AHS/model/v251/segment/ZBR.java) | `09714e83b759a7ece3a0765b2954e9e87dd4fbc967f578ea1e45f0ad0988017f` |
| [src/main/java/org/oscarehr/common/hl7/Hl7Const.java](juno/src/main/java/org/oscarehr/common/hl7/Hl7Const.java) | `061fdc1430c6afc59cace08269c4c77788b37a3f3180202c79895dd01ef8e165` |
| [src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java](juno/src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java) | `ae2c29df30a8343c013b1972d9dd39dffcaf2673c50684cd0aec9bba921204bc` |
| [src/main/java/org/oscarehr/common/hl7/copd/model/v24/group/ZPD_ZTR_PATIENT.java](juno/src/main/java/org/oscarehr/common/hl7/copd/model/v24/group/ZPD_ZTR_PATIENT.java) | `bd363eb81384fc484e76e33c5c9ff9078d7b067fcc21d42068754cbd73977f80` |
| [src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java](juno/src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java) | `0be4609136a4b5b2811a0e9e8a5d579ac54b8079cd3ab77e41fd1d2002007c71` |
| [src/main/java/org/oscarehr/common/web/ClinicManageAction.java](juno/src/main/java/org/oscarehr/common/web/ClinicManageAction.java) | `d2c7438bd0521f65b4b1b9485fc3863541efeb85bce36ef1712eb86e2076a6d8` |
| [src/main/java/org/oscarehr/common/web/SitesManageAction.java](juno/src/main/java/org/oscarehr/common/web/SitesManageAction.java) | `496f848d1e2d7a10674e931a858fee369baa4f9c3d23eda9c5da32aaabb0766d` |
| [src/main/java/org/oscarehr/demographicImport/service/CoPDPreProcessorService.java](juno/src/main/java/org/oscarehr/demographicImport/service/CoPDPreProcessorService.java) | `69e4513695328a4afa71232d0869e0a330c9fa7a3cc5f6f608c1faa889c5dae9` |
| [src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java](juno/src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java) | `772af61cfe742c7884b1b599a1ea6aab9d678be3aa30cc44bde9263c566a6952` |
| [src/main/java/org/oscarehr/provider/service/ProviderService.java](juno/src/main/java/org/oscarehr/provider/service/ProviderService.java) | `9ffbb41b364eef3081c5afb384d2e42fb3bf43ea2e04ea5e833d7e8d386ce8f2` |
| [src/main/java/org/oscarehr/providerBilling/model/ProviderBilling.java](juno/src/main/java/org/oscarehr/providerBilling/model/ProviderBilling.java) | `f1f52d1a2af563037bf9d525ba7ceaa2d2be1b719d32a6b9905aa2396b45f55c` |
| [src/main/java/org/oscarehr/providerBilling/transfer/ProviderBillingTransfer.java](juno/src/main/java/org/oscarehr/providerBilling/transfer/ProviderBillingTransfer.java) | `6bfb067f1c5875fb981d8da26f6f82e74bf6fbc72d0ebb7db1c63994599b544a` |
| [src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java](juno/src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java) | `57d5f6b8f438e1863e4052fbb8b1edcb02fc856f0e42cc222e2d71ebdd4627a4` |
| [src/main/java/org/oscarehr/ws/rest/BillingService.java](juno/src/main/java/org/oscarehr/ws/rest/BillingService.java) | `4c8c4d89e96019db3e14831fe25d730883271fe67345e86e8514043e184075eb` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFacilityTo1.java](juno/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFacilityTo1.java) | `1f1e3b022916246a72cd0541713300c53b5132b8635d31a65547b087b19095c6` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFunctionalCenterTo1.java](juno/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFunctionalCenterTo1.java) | `246988eefe1b1bbf9f2badc39d5a396c08fdf1b5188db7ba1dd83f21bb2ee6f6` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaSkillCodeTo1.java](juno/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaSkillCodeTo1.java) | `dc977e9619ca9759fc0c73aa2515c1a0611764ae7191d82925556155fee07bbf` |
| [src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java](juno/src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java) | `b0284d388818a9bcc559412e708763527de6b962a0edd9a1375fe3f439a35050` |
| [src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java](juno/src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java) | `c9a309279574d939bd7e83ea5e10dd68a8e2312f9196d93f50aadfd201713f63` |
| [src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java](juno/src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java) | `e53ff39eca74ecd70217d1f9ec64d4613516268effbce262650a17c7c9c90610` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/AHSHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/AHSHandler.java) | `cc4a11b959767ce53087bd2c275e319e386ac0150ccf73a0cbe37b633e3983a3` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java) | `703727a85a64d1dea0063c35581ba1683f63db8ad5b944e59bb5fe01a5222946` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T08_T02ConnectCareHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T08_T02ConnectCareHandler.java) | `9eda372b6e90845eb42cb7feb4d88ab74aba9ec05b4375cdfecf2bb0dd2d95a4` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java) | `4df8cf1b88fc5af30a4a129b7e98a120587006672bb31ac574d1e86092ad8627` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v22/SpecimenGateHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v22/SpecimenGateHandler.java) | `d653fc6686ba0d286bd5e4722eab80ab5d7f7fc2eb618b8dbf49be0ea44a3477` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AITLHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AITLHandler.java) | `f4285413024ed4820311f3db6f1374383e9c4e3c1b7c5b7b52c53e6cac61ac89` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java) | `3e6f15fee5e976326dc027891530ae5238a3dbff82d3440809ba999bf33e4e4b` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIORMHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIORMHandler.java) | `ec9496e1e7ce9a590e551f13a949519678e3f05837145c67420422fd4171f11a` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java) | `3479c3ed7a74897678ce078b4dbded96b4879e053de1884a93b0deed666b2cb0` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyCancelHandler.java) | `cfd8655462cbf2d63b076e1f0792f44464564944b4d731527e807eeac7afa0e9` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyHandler.java) | `d85df8d5b326ba0ecf2189e0443db1309fd9172578ee74618b404fe825b37ae8` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingCancelHandler.java) | `83d0d6f4f277a5870ada31fa03ea5960a6c56a6b5574c5dc970caea87ed89a0e` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java) | `42737f1648c6c14b812806361d5e46de8a5a17b20cd1dc5b5bf5ec1d25c766d7` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationAddHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationAddHandler.java) | `c4eb01319d4828e2b28d4915b0c25226e673f5972eee3f7007e0411f3251246f` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java) | `c5dea144e4234aff50eb40233f6f1dd12cfcd695651cfee0fa78be9f2b6dca08` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationEditHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationEditHandler.java) | `3f89bf44bce8dc91272d3b4ab94ecfb960b9dbb08a394c3b77d88484c44f0be7` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyCancelHandler.java) | `947003af162aaf80afffabf457610bdfbc9f1d902cded92eebbe9053404baf96` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyHandler.java) | `d193c1d24b25533fb3f16e0fd0473ae144ade78969cc381c3a5e07e39079ceaa` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareLabCancelHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareLabCancelHandler.java) | `238170b6faf34c42e88bae9154cc9679d5f9d82e1a9bbb8b103da4845940bf1b` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/EIHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/EIHandler.java) | `d2e88e252cff7a8281c08afd0454457d8f7d7e6d2609be1198bf42a1ec5fbb23` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/GLSHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/GLSHandler.java) | `ae79c8efa679afe08ba7626222566a32fd91b54f2aaf5a4d82c31d7a31399cd6` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ProvlabHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ProvlabHandler.java) | `ded10b1f933106a3606ab354b8ebe88e5672c3511152bcf1786b210da3d25513` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestHandler.java) | `cb6008688d56a32b686e4b4ebe014000b5456cb0d5387044a266ac6f31d9acb5` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestORMHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestORMHandler.java) | `da07ed349ee9a74f7ad8ba9bd1453bf1cc46d0fe25f01913de5a0eb60fc314ca` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java) | `f2d9a00cf5607fe397ccdc54592298b9966ffd80c3a626dbae72bb57d0a657f2` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java) | `c66e6945b9ce6e945bf34a4ac09215f27f04c286c39ccf06e5a354660b70bd2b` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java) | `315e2a77ad7d48c91350335d73a73b89c55c4d37e57ef4de40a4762227ae27ca` |
| [src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java](juno/src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java) | `990255467713638629d32197dfba7e83e6f70831bd5b6d8b7c5cdb63cc5b199a` |
| [src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java](juno/src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java) | `ffb33feda3f71e07b1c3de94a70d6b8742a739662a77c5bd57c52f085feeaff9` |
| [src/main/java/oscar/oscarLab/ca/all/upload/handlers/LabHandlerService.java](juno/src/main/java/oscar/oscarLab/ca/all/upload/handlers/LabHandlerService.java) | `4adb67fd6aafed0ba21f962c9c604c10df9e26c7b1ffcf9061a5b677eb021871` |
| [src/main/java/oscar/oscarLab/ca/on/LabResultData.java](juno/src/main/java/oscar/oscarLab/ca/on/LabResultData.java) | `45a422e361020ed45c3f3ca1b300788b361a3701e119a3251ac378b8cafd64cf` |
| [src/main/webapp/admin/clinicAdmin.jsp](juno/src/main/webapp/admin/clinicAdmin.jsp) | `f905ae08d38331a8cbdebc29c9fa8cc147e30936bbfac1006f23c284c81f2caa` |
| [src/main/webapp/admin/provideraddarecord.jsp](juno/src/main/webapp/admin/provideraddarecord.jsp) | `137a5a164a2e54363044565eddcc0eccbef43da22b4361eaf7f1a4debe6cbe1d` |
| [src/main/webapp/admin/provideraddarecordhtm.jsp](juno/src/main/webapp/admin/provideraddarecordhtm.jsp) | `6ff161e6c5b76e0bdcbc4bede4cd330aab789424c65b4b37d312cba4d96a3d84` |
| [src/main/webapp/admin/providerupdate.jsp](juno/src/main/webapp/admin/providerupdate.jsp) | `56a6ac6131b1800ad080fd4a3c3be2d3deebcb60596de521c2425e94364c10bf` |
| [src/main/webapp/admin/providerupdateprovider.jsp](juno/src/main/webapp/admin/providerupdateprovider.jsp) | `0403ae2320af70755e7bae3991b557245fd36b4172db3611bc33be839300804b` |
| [src/main/webapp/admin/sites/sitesAdmin.jsp](juno/src/main/webapp/admin/sites/sitesAdmin.jsp) | `c2ce6249bee3225c740b0da092777debbc412b5e6333d9f9690239d0d6acc735` |
| [src/main/webapp/admin/sites/sitesAdminDetail.jsp](juno/src/main/webapp/admin/sites/sitesAdminDetail.jsp) | `340972c72188281c4a8b7ec656ffc4d69b6c58b032260e0b047842837e3e1842` |
| [src/main/webapp/lab/CA/ALL/labDisplay.jsp](juno/src/main/webapp/lab/CA/ALL/labDisplay.jsp) | `b481d721b9171d32fe568cc3187f1f049655f0a271e923cdf3c4a5e831f1efe6` |
| [src/main/webapp/lab/CA/ALL/labDisplayAjax.jsp](juno/src/main/webapp/lab/CA/ALL/labDisplayAjax.jsp) | `d5b92b7a95e4f4d312cca8ab0f567e2fb30cae210bce8b16c9e59036401c5e24` |
| [src/main/webapp/lab/CA/ALL/testUploader.jsp](juno/src/main/webapp/lab/CA/ALL/testUploader.jsp) | `d419330c5c434a23da7ec9556d88080a8d3a2e12386bf0024fd7a390ab8f5ecb` |
| [src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp](juno/src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp) | `fbb6c205aa7ac067913a1cf9dd687625b9d6ae46188025458f0c135cb22fcd54` |

## spring-boot

[4bf9d63f804db885b88a1ccbeac16b680db3f017](https://github.com/junoemr/junoemr/tree/4bf9d63f804db885b88a1ccbeac16b680db3f017/) · 91 files

| Upstream path | SHA-256 |
| --- | --- |
| [src/main/frontend/src/admin/section/editProviderPage/editProviderAdmin.jsp](spring-boot/src/main/frontend/src/admin/section/editProviderPage/editProviderAdmin.jsp) | `19dd84c02cdb5b0389b6a8222309f2246c04301e995310cf40d7a6b4923b42a0` |
| [src/main/frontend/src/admin/section/editProviderPage/editProviderAdminComponent.js](spring-boot/src/main/frontend/src/admin/section/editProviderPage/editProviderAdminComponent.js) | `8a19d0a38214c9655f2d949d2bc966c4eccbf86fbf5e9bbbbd8505eb84aec1b0` |
| [src/main/frontend/src/admin/section/integrationModules/integrationModulesComponent.js](spring-boot/src/main/frontend/src/admin/section/integrationModules/integrationModulesComponent.js) | `260d56b99666faa4276bfecb31b21f55a123d1d5e75f643f88ff2a31758a0bde` |
| [src/main/frontend/src/common/services/billingService.js](spring-boot/src/main/frontend/src/common/services/billingService.js) | `ad121d4121c9433bdccb7d25b1957168f8ea420ae0ca160443f9106140aa38cf` |
| [src/main/frontend/src/record/record.jsp](spring-boot/src/main/frontend/src/record/record.jsp) | `41a0be8f343a67fc2ec8a03c524f68b4572f7748f52112943f5456799b930ae2` |
| [src/main/frontend/src/record/recordController.js](spring-boot/src/main/frontend/src/record/recordController.js) | `f928983ab5ce83bf4af1b55eaf8180472f060f330f93d23aa6c48efe687d312c` |
| [src/main/frontend/src/settings/integration/integrationSettings.jsp](spring-boot/src/main/frontend/src/settings/integration/integrationSettings.jsp) | `d475f73c7bdc296e1a4041e61103c1de1cff3121e40748f80879f455debca4b2` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFacilityDao.java) | `42fe8aeb519bc3044200f568d859cf3edfdcebd2b59efc91f157bbabae2a3d3c` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFunctionalCenterDao.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaFunctionalCenterDao.java) | `b4fe7517593de9cb9cf6c2e88542549e28e3ea9737f1450e3fc9668126c55460` |
| [src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaSkillCodeDao.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/dao/AlbertaSkillCodeDao.java) | `8fad3fd058405a913de3b7f46488ee65b1f2b0b16456ef1177a14b2f5ccfeca3` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFacility.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFacility.java) | `83165f68f0ba334798a7ec8c5762e72e2cb209b03532ce6b1d991b018178c94e` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFunctionalCenter.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaFunctionalCenter.java) | `6413816f4de3036539e8c0e4084ec186bd9092b5784839b77cb8fcb673c2e31b` |
| [src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaSkillCode.java](spring-boot/src/main/java/org/oscarehr/billing/CA/AB/model/AlbertaSkillCode.java) | `baf8a28bba772b0ee7db5a308756a504715bfd5ad1fdd9f134b2664d90b75257` |
| [src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java](spring-boot/src/main/java/org/oscarehr/billing/CA/service/EligibilityCheckService.java) | `d2173d81ca52de453b599e884cd1d4dfcb917e5eb4f6d7f2ec5b214b04c6614d` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORM_002.java](spring-boot/src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORM_002.java) | `03c00c66e4673c16eef23579ba67e313e4ff925bd7809e1b487e552fb2a32c2d` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORU_R01.java](spring-boot/src/main/java/org/oscarehr/common/hl7/AHS/model/v23/message/ORU_R01.java) | `3bd14cdb5dc3939dd44883114d75752e4000e74da776e307b2fa218180e0edec` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v251/message/ORU_R01.java](spring-boot/src/main/java/org/oscarehr/common/hl7/AHS/model/v251/message/ORU_R01.java) | `0be76aba0977d67c5554e8d27c1d112605c4337bd1afd378fa4f6e4f7a0e3d51` |
| [src/main/java/org/oscarehr/common/hl7/AHS/model/v251/segment/ZBR.java](spring-boot/src/main/java/org/oscarehr/common/hl7/AHS/model/v251/segment/ZBR.java) | `09714e83b759a7ece3a0765b2954e9e87dd4fbc967f578ea1e45f0ad0988017f` |
| [src/main/java/org/oscarehr/common/hl7/Hl7Const.java](spring-boot/src/main/java/org/oscarehr/common/hl7/Hl7Const.java) | `77a07426e7a50468f9806df35d1a0c378642ec2343677e72980847b01606830b` |
| [src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java](spring-boot/src/main/java/org/oscarehr/common/hl7/copd/mapper/DemographicMapper.java) | `e5010f8fabb6811fe563a49a4a45b15817e716eb173bcbe797e8539856d17c0a` |
| [src/main/java/org/oscarehr/common/hl7/copd/model/v24/group/ZPD_ZTR_PATIENT.java](spring-boot/src/main/java/org/oscarehr/common/hl7/copd/model/v24/group/ZPD_ZTR_PATIENT.java) | `bd363eb81384fc484e76e33c5c9ff9078d7b067fcc21d42068754cbd73977f80` |
| [src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java](spring-boot/src/main/java/org/oscarehr/common/hl7/copd/model/v24/segment/ZBA.java) | `13408ac4c9028b8ddb1bd4e90dd7c85f557129f6e0e60e453adbf355bd81c168` |
| [src/main/java/org/oscarehr/common/web/ClinicManageAction.java](spring-boot/src/main/java/org/oscarehr/common/web/ClinicManageAction.java) | `9aefa5027c90d5942ed7be13b83ab383b32880b1e8c60100075bb8e3a1238129` |
| [src/main/java/org/oscarehr/common/web/SitesManageAction.java](spring-boot/src/main/java/org/oscarehr/common/web/SitesManageAction.java) | `496f848d1e2d7a10674e931a858fee369baa4f9c3d23eda9c5da32aaabb0766d` |
| [src/main/java/org/oscarehr/dataMigration/service/CoPDPreProcessorService.java](spring-boot/src/main/java/org/oscarehr/dataMigration/service/CoPDPreProcessorService.java) | `bb8b81620a887c3178a29c1ab6149449b780ee486c5f7d04ebe86e6160ffa32b` |
| [src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java](spring-boot/src/main/java/org/oscarehr/integration/clinicaid/service/ClinicaidAPIService.java) | `7fd1fb6fabfcd5d8df9b0fce658c297c4bb9cb071d75fb65f5fa6eb3d371d8bb` |
| [src/main/java/org/oscarehr/integration/netcare/model/NetcareConfigModel.java](spring-boot/src/main/java/org/oscarehr/integration/netcare/model/NetcareConfigModel.java) | `2e7516d3e15a8dd6e547d1c6260a37da9a7e08f9b98106f39c6d249fd76e513f` |
| [src/main/java/org/oscarehr/integration/netcare/service/NetcareService.java](spring-boot/src/main/java/org/oscarehr/integration/netcare/service/NetcareService.java) | `67fdca4fe937150f87dda626fe36fe0368af7ef749ca19c6f2fa8164cdde1fb8` |
| [src/main/java/org/oscarehr/managers/ProviderManager2.java](spring-boot/src/main/java/org/oscarehr/managers/ProviderManager2.java) | `cdd7be44c8971ae1cc9de60121fd8bb089377479ba1bb7c0fb196c77772f7c5a` |
| [src/main/java/org/oscarehr/managers/model/ProviderSettings.java](spring-boot/src/main/java/org/oscarehr/managers/model/ProviderSettings.java) | `a3e7b1cc094ae125e734f9a175a74e49289d13b09d856d5f56eca01b905ad5e3` |
| [src/main/java/org/oscarehr/provider/search/ProviderCriteriaSearch.java](spring-boot/src/main/java/org/oscarehr/provider/search/ProviderCriteriaSearch.java) | `378c751e54a6ea84754ca699cbf946879668acfc6b84de81cdbfc1585e4d5b0a` |
| [src/main/java/org/oscarehr/provider/service/ProviderService.java](spring-boot/src/main/java/org/oscarehr/provider/service/ProviderService.java) | `1d0fde80cb8be148587e3e7e7d5572ab3eb468d8cd1f4a189d1071cac32f7d91` |
| [src/main/java/org/oscarehr/providerBilling/model/ProviderBilling.java](spring-boot/src/main/java/org/oscarehr/providerBilling/model/ProviderBilling.java) | `f1f52d1a2af563037bf9d525ba7ceaa2d2be1b719d32a6b9905aa2396b45f55c` |
| [src/main/java/org/oscarehr/providerBilling/transfer/ProviderBillingTransfer.java](spring-boot/src/main/java/org/oscarehr/providerBilling/transfer/ProviderBillingTransfer.java) | `6bfb067f1c5875fb981d8da26f6f82e74bf6fbc72d0ebb7db1c63994599b544a` |
| [src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java](spring-boot/src/main/java/org/oscarehr/ws/external/soap/v1/LabUploadWs.java) | `57d5f6b8f438e1863e4052fbb8b1edcb02fc856f0e42cc222e2d71ebdd4627a4` |
| [src/main/java/org/oscarehr/ws/rest/BillingService.java](spring-boot/src/main/java/org/oscarehr/ws/rest/BillingService.java) | `9d4342f2274998244218e22036b0fb5cd1c5b9798db662d1d40aa6920a46c3d2` |
| [src/main/java/org/oscarehr/ws/rest/integrations/netcare/NetcareWebService.java](spring-boot/src/main/java/org/oscarehr/ws/rest/integrations/netcare/NetcareWebService.java) | `49ed77192d42ad904719657934506f23ce2cc464f99c7a5654b1e31bace590b1` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFacilityTo1.java](spring-boot/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFacilityTo1.java) | `1f1e3b022916246a72cd0541713300c53b5132b8635d31a65547b087b19095c6` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFunctionalCenterTo1.java](spring-boot/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaFunctionalCenterTo1.java) | `246988eefe1b1bbf9f2badc39d5a396c08fdf1b5188db7ba1dd83f21bb2ee6f6` |
| [src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaSkillCodeTo1.java](spring-boot/src/main/java/org/oscarehr/ws/rest/transfer/billing/AlbertaSkillCodeTo1.java) | `dc977e9619ca9759fc0c73aa2515c1a0611764ae7191d82925556155fee07bbf` |
| [src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java](spring-boot/src/main/java/org/oscarehr/ws/rest/transfer/providerManagement/ProviderEditFormTo1.java) | `060dddb80d72553a19aecff02dffe27ace95d4a05f5ce83b9b4a05d36bf0a6a0` |
| [src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java](spring-boot/src/main/java/oscar/oscarEncounter/oscarConsultationRequest/config/pageUtil/EctConAddSpecialistAction.java) | `c9a309279574d939bd7e83ea5e10dd68a8e2312f9196d93f50aadfd201713f63` |
| [src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/pageUtil/LabPDFCreator.java) | `2b799fc10a6133923ef6f69bf6a74494d6ccc1421ff026f6e6d471e10d348da8` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/AHSHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/AHSHandler.java) | `e21c8d1006ae2217787666708639aa65f5b41eecd578172ee9944a4b0a2dad86` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareHandler.java) | `082b862d3c245a989c0492fad9d09c020ad517cbf3a7ee11cda0b2e22e1dfc70` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareLabType.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ConnectCareLabType.java) | `56011184d63c521f2dfac4ea3e4e3fbfd661cda7bfcc16853778cadc7b59d8b2` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T08_T02ConnectCareHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T08_T02ConnectCareHandler.java) | `14aa5f35876ae24cbf57a22d49c44c30c2f0a2a5b44b4fa1da60bdfc6229133d` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T11ConnectCareHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/MDM_T11ConnectCareHandler.java) | `b78545086347d48ae2d9f968736396ebc02609f66f4e3fdc360371468101173d` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/ORM_O01ConnectCareCancelHandler.java) | `541869990553c2350caa80ac766740e612f8e6a9982c3dce1ad681e551e8b447` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v22/SpecimenGateHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v22/SpecimenGateHandler.java) | `8251a8ce31dafb62d7b41c9a5fd8a035e3030541f844c4fb0bb1143244fa6fe5` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSMeditechHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSMeditechHandler.java) | `31273192df51995c187e7792b2a8de0e2815168e2239cbdfaa6b22696baa5af3` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralDIHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralDIHandler.java) | `d2a6ba8cc68c97035282031dbd1bb9e83f266f1baaeb7ae3b1b0e8194ee9f066` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AHSRuralHandler.java) | `588da1bf0c4295bcf64d826e99ae655ee4aa471502afb53bbe6dc8b45ef10626` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AITLHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/AITLHandler.java) | `f4285413024ed4820311f3db6f1374383e9c4e3c1b7c5b7b52c53e6cac61ac89` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIHandler.java) | `cac81b74939c6eafe503dab86a13c0619c8bcb0bc775be135285f4a1aa0004f0` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIORMHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSDIORMHandler.java) | `ec9496e1e7ce9a590e551f13a949519678e3f05837145c67420422fd4171f11a` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/CLSHandler.java) | `30d956f945c841d22a63a3b9db67f91c2a9791dda77dfd66b4e5b733c9a39987` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyCancelHandler.java) | `49779aea185abf87bbf9094c3aed5d7ec881570a6aee0ccc045a5631a0890d35` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareCardiologyHandler.java) | `23dd6d8dc30f50b6308c3ae5e53aa71cb36cafc4011f71f34edde25d73a7a6e9` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingCancelHandler.java) | `e6e7adf58fae09c6509bf66bc86058728930e84027191e58b363943ee812b82d` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDiagnosticImagingHandler.java) | `30456fb3b3b4358681ac3979ea7c4c5219f4674d0e05fe68dace17bb52d247a4` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationAddHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationAddHandler.java) | `0e7be79419601b868819d16e3eb5375fb1d073f8882d8660666370d22a4af08e` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationCancelHandler.java) | `8f4dfaf2a20436114289ee1089ee275543bc4f0116af624cf0b6b46b62c07b74` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationEditHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareDocumentationEditHandler.java) | `8fe2045492dbefd5ab7a575821f8279e55a27fe67c59456dfab32951cc3e25a0` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyCancelHandler.java) | `3ee85d1e016f35067099050031affc286790d2c33d329c8db91629e1a9a013c7` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareEndoscopyHandler.java) | `267643a23f5fa451755783f17f90c6b405046c4d575700c9e415aee568df8f65` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareLabCancelHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ConnectCareLabCancelHandler.java) | `6f11ea03755f816e488652650727e8826ac8856917b6fd6c33c8e345048fd6cf` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/EIHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/EIHandler.java) | `d2e88e252cff7a8281c08afd0454457d8f7d7e6d2609be1198bf42a1ec5fbb23` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/GLSHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/GLSHandler.java) | `ae79c8efa679afe08ba7626222566a32fd91b54f2aaf5a4d82c31d7a31399cd6` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ProvlabHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/ProvlabHandler.java) | `ded10b1f933106a3606ab354b8ebe88e5672c3511152bcf1786b210da3d25513` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestHandler.java) | `6afe3405438e8c1fabc48d1d42a9c8f58172a0ab0d8a298278d094d0c9095937` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestORMHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v23/SunquestORMHandler.java) | `da07ed349ee9a74f7ad8ba9bd1453bf1cc46d0fe25f01913de5a0eb60fc314ca` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareLabHandler.java) | `8068130b6054d157013b2259557af12cce4736e74ab7a8220e551d0697e7fdc5` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareProviderCommunicationsHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/AHS/v251/ConnectCareProviderCommunicationsHandler.java) | `98000d9fa5cc7ab3c888e032993d02e5f7dcd94a6ba33ae8dd43233d9904c6bf` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/Factory.java) | `b02af578e35e11c47be66912dd6c46feafe7b0c1f0ae8862dd6e0bf837ae9d6d` |
| [src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/parsers/messageTypes/MDM_T08_T02MessageHandler.java) | `60d1901939d366f6b78f927703d1c2601ef5e4a2a25a69945655244669cca2a9` |
| [src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/upload/MessageUploader.java) | `bc0232a2553be3f3430f58b800a99f4e84273de8a31de94e3fa58a615d6bd584` |
| [src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/upload/handlers/AHSHandler.java) | `ffb33feda3f71e07b1c3de94a70d6b8742a739662a77c5bd57c52f085feeaff9` |
| [src/main/java/oscar/oscarLab/ca/all/upload/handlers/LabHandlerService.java](spring-boot/src/main/java/oscar/oscarLab/ca/all/upload/handlers/LabHandlerService.java) | `4adb67fd6aafed0ba21f962c9c604c10df9e26c7b1ffcf9061a5b677eb021871` |
| [src/main/java/oscar/oscarLab/ca/on/LabResultData.java](spring-boot/src/main/java/oscar/oscarLab/ca/on/LabResultData.java) | `45a422e361020ed45c3f3ca1b300788b361a3701e119a3251ac378b8cafd64cf` |
| [src/main/webapp/admin/clinicAdmin.jsp](spring-boot/src/main/webapp/admin/clinicAdmin.jsp) | `a65f109af7a39a8b3b32a61eac7b20b7c1a57b3573ff95f58cd501f6ff408e66` |
| [src/main/webapp/admin/provideraddarecord.jsp](spring-boot/src/main/webapp/admin/provideraddarecord.jsp) | `27a2c79031610ce4dbfd2c2712959af23547da74cf2953c47dfd432c3a348ff1` |
| [src/main/webapp/admin/provideraddarecordhtm.jsp](spring-boot/src/main/webapp/admin/provideraddarecordhtm.jsp) | `a74bfeddea4ecae59f8a027da2fd6f6144d06eaa267e28964772e145cfe29270` |
| [src/main/webapp/admin/providerupdate.jsp](spring-boot/src/main/webapp/admin/providerupdate.jsp) | `f76d565803da49624f11829d87d869534cccab180038b52af7b4bdeffcc489ac` |
| [src/main/webapp/admin/providerupdateprovider.jsp](spring-boot/src/main/webapp/admin/providerupdateprovider.jsp) | `2a8e70ea8633b986255e786a237ddf5f5406a90a6c1bb8f92e2ddf2e018290da` |
| [src/main/webapp/admin/sites/sitesAdmin.jsp](spring-boot/src/main/webapp/admin/sites/sitesAdmin.jsp) | `c2ce6249bee3225c740b0da092777debbc412b5e6333d9f9690239d0d6acc735` |
| [src/main/webapp/admin/sites/sitesAdminDetail.jsp](spring-boot/src/main/webapp/admin/sites/sitesAdminDetail.jsp) | `340972c72188281c4a8b7ec656ffc4d69b6c58b032260e0b047842837e3e1842` |
| [src/main/webapp/lab/CA/ALL/labDisplay.jsp](spring-boot/src/main/webapp/lab/CA/ALL/labDisplay.jsp) | `f632374c6f063d73c5d6bce64da4c1fe960e35cfc98f2508be0f2e44dfa82393` |
| [src/main/webapp/lab/CA/ALL/labDisplayAjax.jsp](spring-boot/src/main/webapp/lab/CA/ALL/labDisplayAjax.jsp) | `5817bc6a4625ccc8996705ab20c3b7abd9bfb4d5ec1b2eb35951a88c25780645` |
| [src/main/webapp/lab/CA/ALL/testUploader.jsp](spring-boot/src/main/webapp/lab/CA/ALL/testUploader.jsp) | `09045ad9f2bd1fb10c43f191c28f1d6f89b313c1a4d4b64bad1a3c7ea667514a` |
| [src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp](spring-boot/src/main/webapp/oscarEncounter/oscarConsultationRequest/config/AddSpecialist.jsp) | `fbb6c205aa7ac067913a1cf9dd687625b9d6ae46188025458f0c135cb22fcd54` |
