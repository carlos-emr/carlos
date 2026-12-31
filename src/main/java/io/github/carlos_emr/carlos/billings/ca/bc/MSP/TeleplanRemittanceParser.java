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
 * Modifications by CARLOS Contributors, 2026: rewritten from GenTa2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS25;

/**
 * Reads the records of a remittance of MSP into the rows that the clinic keeps of them. A record is a line with fields of
 * fixed width (Teleplan 4.8, 3.7 to 3.13); every text is kept as it stands there, with its blanks and with the letter that
 * can stand for the last digit of a negative amount.
 *
 * <p>What a line does not say, that is the name of the file and the summary that the record belongs to, is added by
 * {@link TeleplanRemittanceImportService}.
 *
 * @since 2026-12-31
 */
final class TeleplanRemittanceParser {

    private TeleplanRemittanceParser() {
    }

    /** Reads a summary of what MSP pays to one payee (S21). */
    static TeleplanS21 summary(String line) {
        TeleplanS21 row = new TeleplanS21();
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPayeeName(line.substring(35, 60));
        row.setAmountBilled(line.substring(60, 69));
        row.setAmountPaid(line.substring(69, 78));
        row.setBalanceForward(line.substring(78, 87));
        row.setCheque(line.substring(87, 96));
        row.setNewBalance(line.substring(96, 105));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads a claim that was paid as billed (S01). */
    static TeleplanS00 paid(String line) {
        TeleplanS00 row = new TeleplanS00();
        row.setS00Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPractitionerNo(line.substring(35, 40));
        row.setMspRcdDate(line.substring(117, 125));
        row.setInitial("");
        row.setSurname("");
        row.setPhn("");
        row.setPhnDepNo("");
        row.setServiceDate("");
        row.setToday("");
        row.setBillNoServices("");
        row.setBillClafCode("");
        row.setBillFeeSchedule("");
        row.setBillAmount("");
        row.setPaidNoServices("");
        row.setPaidClafCode("");
        row.setPaidFeeSchedule("");
        row.setPaidAmount(line.substring(110, 117));
        row.setOfficeNo(line.substring(103, 110));
        row.setExp1("");
        row.setExp2("");
        row.setExp3("");
        row.setExp4("");
        row.setExp5("");
        row.setExp6("");
        row.setExp7("");
        row.setAjc1(line.substring(40, 42));
        row.setAja1(line.substring(42, 49));
        row.setAjc2(line.substring(49, 51));
        row.setAja2(line.substring(51, 58));
        row.setAjc3(line.substring(58, 60));
        row.setAja3(line.substring(60, 67));
        row.setAjc4(line.substring(67, 69));
        row.setAja4(line.substring(69, 76));
        row.setAjc5(line.substring(76, 78));
        row.setAja5(line.substring(78, 85));
        row.setAjc6(line.substring(85, 87));
        row.setAja6(line.substring(87, 94));
        row.setAjc7(line.substring(94, 96));
        row.setAja7(line.substring(96, 103));
        row.setPaidRate(line.substring(125, 127));
        row.setPlanRefNo("");
        row.setClaimSource("");
        row.setPreviousPaidDate("");
        row.setIcBcWcb(line.substring(127, 135));
        row.setInsurerCode(line.substring(135, 137));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads a claim with explanations: S02 paid, S03 refused, S00 of another data centre. */
    static TeleplanS00 explained(String line) {
        TeleplanS00 row = new TeleplanS00();
        row.setS00Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPractitionerNo(line.substring(35, 40));
        row.setMspRcdDate(line.substring(40, 48));
        row.setInitial(line.substring(48, 50));
        row.setSurname(line.substring(50, 68));
        row.setPhn(line.substring(68, 78));
        row.setPhnDepNo(line.substring(78, 80));
        row.setServiceDate(line.substring(80, 88));
        row.setToday(line.substring(88, 90));
        row.setBillNoServices(line.substring(90, 93));
        row.setBillClafCode(line.substring(93, 95));
        row.setBillFeeSchedule(line.substring(95, 100));
        row.setBillAmount(line.substring(100, 107));
        row.setPaidNoServices(line.substring(107, 110));
        row.setPaidClafCode(line.substring(110, 112));
        row.setPaidFeeSchedule(line.substring(112, 117));
        row.setPaidAmount(line.substring(117, 124));
        row.setOfficeNo(line.substring(124, 131));
        row.setExp1(line.substring(131, 133));
        row.setExp2(line.substring(133, 135));
        row.setExp3(line.substring(135, 137));
        row.setExp4(line.substring(137, 139));
        row.setExp5(line.substring(139, 141));
        row.setExp6(line.substring(141, 143));
        row.setExp7(line.substring(143, 145));
        row.setAjc1(line.substring(145, 147));
        row.setAja1(line.substring(147, 154));
        row.setAjc2(line.substring(154, 156));
        row.setAja2(line.substring(156, 163));
        row.setAjc3(line.substring(163, 165));
        row.setAja3(line.substring(165, 172));
        row.setAjc4(line.substring(172, 174));
        row.setAja4(line.substring(174, 181));
        row.setAjc5(line.substring(181, 183));
        row.setAja5(line.substring(183, 190));
        row.setAjc6(line.substring(190, 192));
        row.setAja6(line.substring(192, 199));
        row.setAjc7(line.substring(199, 201));
        row.setAja7(line.substring(201, 208));
        row.setPaidRate("");
        row.setPlanRefNo(line.substring(208, 218));
        row.setClaimSource(line.substring(218, 219));
        row.setPreviousPaidDate(line.substring(219, 227));
        row.setIcBcWcb(line.substring(229, 237));
        row.setInsurerCode(line.substring(227, 229));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads a claim that MSP holds back (S04). */
    static TeleplanS00 held(String line) {
        TeleplanS00 row = new TeleplanS00();
        row.setS00Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPractitionerNo(line.substring(35, 40));
        row.setMspRcdDate(line.substring(40, 48));
        row.setInitial("");
        row.setSurname("");
        row.setPhn("");
        row.setPhnDepNo("");
        row.setServiceDate("");
        row.setToday("");
        row.setBillNoServices("");
        row.setBillClafCode("");
        row.setBillFeeSchedule("");
        row.setBillAmount("");
        row.setPaidNoServices("");
        row.setPaidClafCode("");
        row.setPaidFeeSchedule("");
        row.setPaidAmount("");
        row.setOfficeNo(line.substring(48, 55));
        row.setExp1(line.substring(55, 57));
        row.setExp2(line.substring(57, 59));
        row.setExp3(line.substring(59, 61));
        row.setExp4(line.substring(61, 63));
        row.setExp5(line.substring(63, 65));
        row.setExp6(line.substring(65, 67));
        row.setExp7(line.substring(67, 69));
        row.setAjc1("");
        row.setAja1("");
        row.setAjc2("");
        row.setAja2("");
        row.setAjc3("");
        row.setAja3("");
        row.setAjc4("");
        row.setAja4("");
        row.setAjc5("");
        row.setAja5("");
        row.setAjc6("");
        row.setAja6("");
        row.setAjc7("");
        row.setAja7("");
        row.setPaidRate("");
        row.setPlanRefNo("");
        row.setClaimSource("");
        row.setPreviousPaidDate("");
        row.setIcBcWcb(line.substring(69, 77));
        row.setInsurerCode(line.substring(77, 79));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads an adjustment of a payment (S23, S24). */
    static TeleplanS23 adjustment(String line) {
        TeleplanS23 row = new TeleplanS23();
        row.setS23Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setAjc(line.substring(35, 37));
        row.setAji(line.substring(37, 49));
        row.setAjm(line.substring(49, 69));
        row.setCalcMethod(line.substring(69, 70));
        row.setrPercent(line.substring(70, 75));
        row.setoPercent(line.substring(75, 80));
        row.setgAmount(line.substring(80, 89));
        row.setrAmount(line.substring(89, 98));
        row.setoAmount(line.substring(98, 107));
        row.setBalanceForward(line.substring(107, 116));
        row.setAdjMade(line.substring(116, 125));
        row.setAdjOutstanding(line.substring(125, 134));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads a message to the practitioners (S25). */
    static TeleplanS25 message(String line) {
        TeleplanS25 row = new TeleplanS25();
        row.setS25Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPractitionerNo(line.substring(35, 40));
        row.setMessage(line.substring(40, 120));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads the total of one practitioner (S22). */
    static TeleplanS22 practitioner(String line) {
        TeleplanS22 row = new TeleplanS22();
        row.setS22Type(line.substring(0, 3));
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayment(line.substring(15, 23));
        row.setLineCode(line.charAt(23));
        row.setPayeeNo(line.substring(24, 29));
        row.setMspCtlNo(line.substring(29, 35));
        row.setPractitionerNo(line.substring(35, 40));
        row.setPractitionerName(line.substring(40, 65));
        row.setAmountBilled(line.substring(65, 74));
        row.setAmountPaid(line.substring(74, 83));
        row.setFiller(TeleplanRemittanceFields.filler(line));
        return row;
    }

    /** Reads a claim that MSP refused before it was processed (C12). */
    static TeleplanC12 refusal(String line) {
        TeleplanC12 row = new TeleplanC12();
        row.setDataCentre(line.substring(3, 8));
        row.setDataSeq(line.substring(8, 15));
        row.setPayeeNo(line.substring(15, 20));
        row.setPractitionerNo(line.substring(20, 25));
        row.setExp1(line.substring(25, 27));
        row.setExp2(line.substring(27, 29));
        row.setExp3(line.substring(29, 31));
        row.setExp4(line.substring(31, 33));
        row.setExp5(line.substring(33, 35));
        row.setExp6(line.substring(35, 37));
        row.setExp7(line.substring(37, 39));
        row.setOfficeFolioClaimNo(line.substring(39, 46));
        row.setFiller(line.substring(46, 70));
        return row;
    }
}
