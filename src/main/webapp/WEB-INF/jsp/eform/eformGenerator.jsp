<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="eFormGenerator.title"/></title>
    <carlos:stylesheet href="/css/eform/eformGenerator.css"/>
    <carlos:script src="/library/eforms/jsgraphics.js"/>
    <carlos:script src="/js/eform/eformGenerator.js" defer="defer"/>
</head>
<body>
<div id="eformGeneratorRoot" data-settings="${carlos:forJsonAttribute(page.settings)}">

<img id="BGImage" src="${pageContext.request.contextPath}/images/transparent_icon.gif" alt="BGImage" style="position: absolute; left: 0px; top: 0px;">


<!-- this form  used for injecting html in to Edit E-Form  efmformmanageredit -->
<form method="post" action="${pageContext.request.contextPath}/eform/efmformmanageredit" id="toSave">
    <input type="hidden" name="formHtmlName" id="formHtmlName"/>
    <input type="hidden" name="formHtmlG" id="formHtmlG"/>
</form>

<form method="post" name="generator" id="generator">

    <div id="Wizard" class="DoNotPrint"
         style="position: absolute; left:750px; top: 0px; width: 500px; padding:5px; height: 1010px; overflow-y: scroll;">
        <h2><fmt:message key="eFormGenerator.title"/> 7.4</h2>
        <span class="h1"><fmt:message key="eFormGenerator.title"/></span>
        <a data-gen-action="show" data-gen-target="all"><fmt:message key="eFormGenerator.expandAll"/></a>/
        <a data-gen-action="hide" data-gen-target="all"><fmt:message key="eFormGenerator.collapseAll"/></a>
        <p><label for="snappiness">Snap to grid (0 is off)</label>
            <select name="snappiness" id="snappiness"
                    data-gen-action="snapChange" data-gen-event="change">
                <option>0</option>
                <option>4</option>
                <option>5</option>
                <option selected>6</option>
                <option>7</option>
                <option>8</option>
                <option>9</option>
                <option>10</option>
            </select>

        <hr>
        <span class="h2">1. <fmt:message key="eFormGenerator.loadImage"/>:</span> <a
            data-gen-action="show" data-gen-target="Section1"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section1"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section1">
            <p>
                <select name="imageName" id="imageName">
                    <option value=""><fmt:message key="eFormGenerator.imageChooseSelect"/>...</option>
                    <c:forEach items="${page.imageNames}" var="imgName"><option value="${carlos:forHtmlAttribute(imgName)}"><carlos:encode value="${imgName}"/></option></c:forEach>
                </select>
                <fmt:message key="eFormGenerator.page"/>
                <input type="text" name="page" id="page" style="width:30px" value="" readonly>
            </p>


            <!-- <p><b>Image Name:</b><input type="text" name="imageName" id="imageName"></p> -->
            <p> - <fmt:message key="eFormGenerator.imageUploadPrompt"/> <fmt:message key="eFormGenerator.imageUploadLink"/></p>
            <p><b>Orientation of form:</b><br>
                <input type="radio" name="Orientation" id="OrientPortrait" value="750" checked><fmt:message key="eFormGenerator.imagePortrait"/><br>
                <input type="radio" name="Orientation" id="OrientLandscape" value="1000"><fmt:message key="eFormGenerator.imageLandscape"/><br>
                <input type="radio" name="Orientation" id="OrientCustom" value="CustomWidth"><fmt:message key="eFormGenerator.imageCustom"/> <input type="text" name="OrientCustomValue"
                                                                  id="OrientCustomValue" style="width:100px;">
                <fmt:message key="eFormGenerator.imageEnterInteger"/><br>
                <input type="button" value="<fmt:message key="eFormGenerator.imageLoadButton"/>"
                       data-gen-action="loadImage">
            </p>
            <p><fmt:message key="eFormGenerator.image.RedOutlinehint"/></p>

        </div>

        <hr>

        <span class='h2'>2. <fmt:message key="eFormGenerator.eFormName"/></span> <a
            data-gen-action="show" data-gen-target="Section2"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section2"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section2">
            <p><fmt:message key="eFormGenerator.nameInstruction"/><input type="text" name="eFormName" id="eFormName">
            </p>
        </div>

        <hr>

        <span class='h2'>3. <fmt:message key="eFormGenerator.gender"/> Radio and Parent Child boxes</span> <a
            data-gen-action="show" data-gen-target="Section3"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section3"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section3">
            <p><fmt:message key="eFormGenerator.genderCheckbox"/><br> <input name="preCheckGender" id="preCheckGender"
                                                                              type="checkbox"
                                                                              data-gen-action="toggleView" data-gen-target="Section3a"><fmt:message key="eFormGenerator.GenderCheckbox"/><br>
                <input name="XboxType" id="XboxType" type="checkbox"
                       data-gen-action="toggleView" data-gen-target="Section3a"><fmt:message key="eFormGenerator.GenderXbox"/>
            </p>
            <div id="Section3a" style="display:none">
                <table>
                    <tr>
                        <td><span><b><fmt:message key="eFormGenerator.genderMale"/></b>: </span></td>
                        <td><input name="Male" id="Male" type="button"
                                   value='<fmt:message key="eFormGenerator.genderMaleButton"/>'
                                   data-gen-action="setSwitchOn"></td>
                    </tr>
                    <tr>
                        <td><span><b><fmt:message key="eFormGenerator.genderFemale"/></b>:</span></td>
                        <td><input name="Female" id="Female" type="button"
                                   value='<fmt:message key="eFormGenerator.genderFemaleButton"/>'
                                   data-gen-action="setSwitchOn"></td>
                    </tr>
                </table>
            </div>

            <p><fmt:message key="eFormGenerator.radio"/><br>
                <!-- <input name="radio" id="radio" type="checkbox" data-gen-action="toggleView" data-gen-target="Section3b"><fmt:message key="eFormGenerator.radioCheckbox"/><br> -->
                <input name="radioX" id="radioX" type="checkbox"
                       data-gen-action="toggleViewBgWhite" data-gen-target="Section3b">Add
                Radio Xboxes</p>

            <div id="Section3b" style="display:none">
                <span><b><fmt:message key="eFormGenerator.radioLabel"/></b>: </span>
                <input name="RadioButton" id="RadioButton" type="button"
                       value='<fmt:message key="eFormGenerator.radioButton"/>' data-gen-action="setSwitchOn">
                <br>
                <span><fmt:message key="eFormGenerator.radioHint"/></span><input type="text" name="RadioName"
                                                                                  id="RadioName" style="width:200px;"
                                                                                  value="radio">
            </div>
            <p><fmt:message key="eFormGenerator.parent"/><br> <input name="parentchild" id="parentchild"
                                                                      type="checkbox"
                                                                      data-gen-action="toggleView" data-gen-target="Section3c"><fmt:message key="eFormGenerator.parentCheckbox"/></p>
            <div id="Section3c" style="display:none">
                <table>
                    <tr>
                        <td><span><b><fmt:message key="eFormGenerator.parentLabel"/></b>: </span></td>
                        <td><input name="Parent" id="Parent" type="button"
                                   value='<fmt:message key="eFormGenerator.parentButton"/>'
                                   data-gen-action="addParent">
                        </td>

                    </tr>
                    <tr>
                        <td><span><b><fmt:message key="eFormGenerator.childLabel"/></b>: </span></td>
                        <td><input name="Child" id="Child" type="button"
                                   value='<fmt:message key="eFormGenerator.childButton"/>'
                                   data-gen-action="addChild">
                        </td>

                    </tr>
                </table>
            </div>
        </div>
        <hr>


        <span class='h2'>4. <fmt:message key="eFormGenerator.signature"/></span><a
            data-gen-action="show" data-gen-target="Section4"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section4"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section4">
            <input type="checkbox" name="AddStamp2" id="AddStamp2"
                   data-gen-action="toggleViewPair" data-gen-target="Section4e" data-gen-target2="Section4f"><span><b>Add Signature Stamps to this form</b></span><br>
            <div id="Section4e" style="display:none">
                <input type="radio" name="D" id="Delegation" checked><label for="Delegation"><span><b>MRP Signature by Delegation</b> <fmt:message key="eFormGenerator.stampDelegationRule"/></span></label><br>
                <input type="radio" name="D" id="Strict"><label for="Strict"><span><i>Strict User Signatures</i> Only signed in users can stamp</span></label>
            </div>
            <div id="Section4f" style="display:none">
                <input type="button" name="AddSignatureBox3" id="AddSignatureBox3" style="width:400px; color:red"
                       value="Click here, then drag a box around the signature area"
                       data-gen-action="armStamp2"><br>
                <span>Signatures image files <code>consult_sig_xxx.png</code> where xxx is the OSCAR provider no., are uploaded to eform images</span><br>
            </div>
            <span id="classic" style="display:none">
		<br>
		<input type="checkbox" name="AddSignatureClassic" id="AddSignatureClassic"
               data-gen-action="toggleView" data-gen-target="Section4d"><fmt:message key="eFormGenerator.classic"/>
		<br>
	</span>
            <div id="Section4d" style="display:none">
                <input type="button" name="AddClassicSignatureBox" id="AddClassicSignatureBox" style="width:400px"
                       value="<fmt:message key="eFormGenerator.signatureLocationButton"/>"
                       data-gen-action="armClassicSig">
                <br>
            </div>
            <br>
            <span>
	<input type="checkbox" name="AddSignature" id="AddSignature"
           data-gen-action="toggleView" data-gen-target="Section4a"><fmt:message key="eFormGenerator.freehand"/>
                <!-- Add A Freehand Signature area to this form--> <br>
    </span>
            <div id="Section4a" style="display:none">
                <input type="button" name="AddSignatureBox1" id="AddSignatureBox1" style="width:400px"
                       value="<fmt:message key="eFormGenerator.signatureLocationButton"/>"
                       data-gen-action="armFreehandSig">
                <br>Signature Color
                <select id="sigColor" data-gen-action="sigColor" data-gen-event="change">
                    <option value="black" selected>black</option>
                    <option value="blue">blue</option>
                    <option value="green">green</option>
                    <option value="red">red</option>
                    <option value="orange">orange</option>
                    <option value="purple">purple</option>
                    <option value="brown">brown</option>
                </select>
                Signature Line Color
                <select id="sigLineColor" data-gen-action="sigLineColor" data-gen-event="change">
                    <option value="rgba(255, 255, 255, 0.0)" selected>none</option>
                    <option value="#000000">black</option>
                    <option value="#0000FF">blue</option>
                    <option value="#00FF00">green</option>
                    <option value="#FF0000">red</option>
                </select><br>
                Boundary Type
                <select id="sigBorderType"
                        data-gen-action="sigBorder" data-gen-event="change">
                    <option value="none">none</option>
                    <option value="dotted" selected>dotted</option>
                    <option value="dashed">dashed</option>
                    <option value="solid">solid</option>
                    <option value="double">double</option>
                    <option value="groove">groove</option>
                </select>
                Boundary Color
                <select id="sigBorderColor"
                        data-gen-action="sigBorder" data-gen-event="change">
                    <option value="black">black</option>
                    <option value="blue" selected>blue</option>
                    <option value="green">green</option>
                    <option value="red">red</option>
                    <option value="orange">orange</option>
                    <option value="yellow">yellow</option>
                    <option value="purple">purple</option>
                    <option value="brown">brown</option>
                </select><br>
            </div>


            <input type="checkbox" name="AddStamp" id="AddStamp"
                   data-gen-action="toggleViewPair" data-gen-target="Section4b" data-gen-target2="Section4c"><span><fmt:message key="eFormGenerator.stamp"/></span><br>
            <div id="Section4b" style="display:none">
                <input type="button" name="AddSignatureBox2" id="AddSignatureBox2" style="width:400px"
                       value="Click here, then drag a box around the signature area"
                       data-gen-action="armStamp">
            </div>
            <div id="Section4c" style="display:none">
                <br><fmt:message key="eFormGenerator.signatureFragment"/>
                <input type="text" name="UserList" id="UserList" style="width:200px;">
                <br><fmt:message key="eFormGenerator.signatureImage"/>
                <input type="text" name="SignatureList" id="SignatureList" style="width:200px;">
                <br>
                <input type="button" name="AddToUserSignatureList" id="AddToUserSignatureList"
                       value="<fmt:message key="eFormGenerator.signatureAddButton"/>"
                       data-gen-action="addUserSig">
                <input type="button" name="EmptyUserSignatureList" id="EmptyUserSignatureList"
                       value="<fmt:message key="eFormGenerator.signatureEmptyButton"/>"
                       data-gen-action="emptyUserSig">
                <br>
                <ul id="UserSignatureList"
                    style="list-style-type:none; list-style: none; margin-left: 50px; padding-left: 1em; text-indent: -1em">
                    <li>
                        zapski|PHC.png
                    </li>
                    <li>
                        acasse|MLL.png
                    </li>
                    <li>
                        mith|PJS.png
                    </li>
                    <li>
                        urrie|LNC.png
                    </li>
                    <li>
                        awson|HAL.png
                    </li>
                    <li>
                        ears|STS.png
                    </li>
                    <li>
                        eller|MKK.png
                    </li>
                </ul>
            </div>

        </div>

        <hr>


        <span class='h2'>5. <fmt:message key="eFormGenerator.input"/></span> <a
            data-gen-action="show" data-gen-target="Section5"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section5"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section5">
            <span class='h3'><fmt:message key="eFormGenerator.inputType"/></span>
            <p>
                <input type="radio" name="inputType" id="Text" value="text"
                       data-gen-action="inputText"><fmt:message key="eFormGenerator.inputTypeText"/>
                <input type="radio" name="inputType" id="Textbox" value="textarea"
                       data-gen-action="inputTextarea"><fmt:message key="eFormGenerator.inputTypeTextArea"/>
                <input type="radio" name="inputType" id="Checkbox" value="checkbox"
                       data-gen-action="inputCheckbox"><fmt:message key="eFormGenerator.inputTypeCheckbox"/>
                <input type="radio" name="inputType" id="Xbox" value="Xbox"
                       data-gen-action="inputXbox"><fmt:message key="eFormGenerator.inputTypeXbox"/>
            </p>

            <span class='h3'><fmt:message key="eFormGenerator.inputAuto"/></span>
            <ul style="list-style-type:none">
                <li id='SectionCustomText' style="display:block">
                    <input type="radio" name="AutoPopType" id="AutoPopCustom" value="custom"><fmt:message key="eFormGenerator.inputTypeCustom"/><input type="text" name="inputValue" id="inputValue"
                                                                     value=""></li>
                <li id='SectionDatabase' style="display:block">
                    <input type="radio" name="AutoPopType" id="AutoPopDatabase" value="database"><fmt:message key="eFormGenerator.inputTypeData"/>
                    <select name="oscarDB" id="oscarDB">
                        <option value=""><fmt:message key="eFormGenerator.inputTypeDataButton"/></option>
                        <c:forEach items="${page.dbTagNames}" var="tagName"><option value="${carlos:forHtmlAttribute(tagName)}"><carlos:encode value="${tagName}"/></option></c:forEach>
                    </select></li>
                <li id="SectionImportMeasurements" style="display:block;">
                    <input type="radio" name="AutoPopType" id="AutoPopMeasurements" value="measurements"><fmt:message key="eFormGenerator.inputTypeMeasurements"/><br>
                    <table>
                        <tr>
                            <td>
                                <p><fmt:message key="eFormGenerator.inputTypeMeasurementsType"/><br>
                                    <select name="MeasurementList" id="MeasurementList">
                                        <option value="" selected="selected"><fmt:message key="eFormGenerator.inputTypeMeasurementsButton"/></option>
                                        <option value="HT">HT</option>
                                        <option value="WT">WT</option>
                                        <option value="BP">BP</option>
                                        <option value="BMI">BMI</option>
                                        <option value="WAIS">WAIS (waist)</option>
                                        <option value="WC">WC (waist circ.)</option>
                                        <option value="G">Gravida</option>
                                        <option value="P">Para</option>
                                        <option value="LMP">LMP</option>
                                        <option value="SMK">Smoking</option>
                                        <option value="HbAi">HbAi</option>
                                        <option value="A1C">A1C</option>
                                        <option value="FBS">FBS</option>
                                        <option value="TG">TG</option>
                                        <option value="LDL">LDL</option>
                                        <option value="HDL">HDL</option>
                                        <option value="TCHD">TCHD</option>
                                        <option value="TCHL">TCHL</option>
                                        <option value="EGFR">EGFR</option>
                                        <option value="SCR">SCR (Cr)</option>
                                        <option value="ACR">ACR</option>
                                    </select>
                                </p>
                            </td>
                            <td><p><fmt:message key="eFormGenerator.inputTypeMeasurementsCustom"/><br>
                                <input type="text" name="MeasurementCustom" id="MeasurementCustom" style="width:50px;">
                            </p>
                            </td>
                            <td>
                                <p><fmt:message key="eFormGenerator.inputTypeMeasurementsField"/><br>
                                    <select name="MeasurementField" id="MeasurementField">
                                        <option value="value"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonValue"/></option>
                                        <option value="dateObserved"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonDateObserved"/></option>
                                        <option value="comments"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonComment"/></option>
                                    </select>
                                </p>
                            </td>
                        </tr>
                    </table>
                </li>
                <li id='SectionPrecheck' style="display:none"><input name="preCheck" id="preCheck"
                                                                     type="checkbox"><fmt:message key="eFormGenerator.precheck"/></li>

            </ul>


            <span id="c_formating"><span class='h3'><fmt:message key="eFormGenerator.inputFormat"/></span>
			<br>
			<fmt:message key="eFormGenerator.inputFormatFont"/>
				<select id="fontFamily">
					 <option value="sans-serif"><fmt:message key="eFormGenerator.inputFormatSelectSans"/></option>
					 <option value="serif"><fmt:message key="eFormGenerator.inputFormatSelectSerif"/></option>
					 <option value="monospace"><fmt:message key="eFormGenerator.inputFormatSelectMono"/></option>
				</select>
			<fmt:message key="eFormGenerator.inputFormatStyle"/>
				<select id="fontStyle">
					 <option value="normal"><fmt:message key="eFormGenerator.inputFormatStyleNormal"/></option>
					 <option value="italic"><fmt:message key="eFormGenerator.inputFormatStyleItalic"/></option>
				</select>
			<span id="wtalign"><fmt:message key="eFormGenerator.inputFormatWeight"/>
				<select id="fontWeight">
					 <option value="normal"><fmt:message key="eFormGenerator.inputFormatStyleNormal"/></option>
					 <option value="bold"><fmt:message key="eFormGenerator.inputFormatWeightBold"/></option>
					 <option value="bolder"><fmt:message key="eFormGenerator.inputFormatWeightBolder"/></option>
					 <option value="lighter"><fmt:message key="eFormGenerator.inputFormatWeightLighter"/></option>
				</select>
			<br></span>
			<fmt:message key="eFormGenerator.inputFormatSize"/><input type="text" name="fontSize" id="fontSize"
                                                                       style="width:50px" value="12"><fmt:message key="eFormGenerator.inputFormatSizehint"/>
			<fmt:message key="eFormGenerator.inputFormatAlign"/>
				<select id="textAlign">
					<option value="left"><fmt:message key="eFormGenerator.inputFormatAlignLeft"/></option>
					<option value="center"><fmt:message key="eFormGenerator.inputFormatAlignCenter"/></option>
					<option value="right"><fmt:message key="eFormGenerator.inputFormatAlignRight"/></option>
					<option value="justify"><fmt:message key="eFormGenerator.inputFormatAlignJustify"/></option>
				</select>
			<br>
			<br><fmt:message key="eFormGenerator.inputFormatBackground"/>
				<select id="bgColor">
					<option value="transparent"><fmt:message key="eFormGenerator.inputFormatBackgroundTransparent"/></option>
					<option value="white"><fmt:message key="eFormGenerator.inputFormatBackgroundWhite"/></option>
				</select><br>
				- <fmt:message key="eFormGenerator.inputFormatBackgroundhint"/>




	<span class='h3'><fmt:message key="eFormGenerator.inputName"/></span>
	    <br>
	    			<fmt:message key="eFormGenerator.inputClass"/>
        				<select id="inputClass">
        					 <option value="" selected><fmt:message key="eFormGenerator.inputClassNone"/></option>
        					 <option value="parent-field"><fmt:message key="eFormGenerator.inputClassParent"/></option>
        					 <option value="child-"><fmt:message key="eFormGenerator.inputClassChild"/></option>
        				</select>
        		    <fmt:message key="eFormGenerator.inputParentclass"/><input type="text" name="inputParentclass"
                                                                                id="inputParentclass"
                                                                                style="width:100px" value="">

        <br>
		<br><input type="radio" name="InputNameType" id="InputNameAuto" value="Auto" checked><fmt:message key="eFormGenerator.inputNameSeq"/><br>
				- <fmt:message key="eFormGenerator.inputNameSeqPrefix"/><input type="text" name="AutoNamePrefix"
                                                                                id="AutoNamePrefix" style="width:100px"
                                                                                value="AutoName"><br>
			<input type="radio" name="InputNameType" id="InputNameCustom" value="Custom"><fmt:message key="eFormGenerator.inputNameSeqCustom"/>
				<input type="text" name="inputName" id="inputName">
				<br>
				- <fmt:message key="eFormGenerator.inputNameSeqCustomhint1"/><br>
				- <fmt:message key="eFormGenerator.inputNameSeqCustomhint2"/>
			<br></span>
            <span id="iiimeasures"><input type="radio" name="InputNameType" id="InputNameMeasurement"
                                          value="Measurement"><fmt:message key="eFormGenerator.inputNameMeasurement"/></span><br>
            <table>
                <tr>
                    <td>
                        <p><fmt:message key="eFormGenerator.inputNameMeasurementType"/><br>
                            <select name="ExportMeasurementList" id="ExportMeasurementList">
                                <option value="" selected="selected"><fmt:message key="eFormGenerator.inputNameMeasurementButton"/></option>
                                <option value="HT">HT</option>
                                <option value="WT">WT</option>
                                <option value="BP">BP</option>
                                <option value="BMI">BMI</option>
                                <option value="WAIS">WAIS (waist)</option>
                                <option value="WC">WC (waist circ.)</option>
                                <option value="G">Gravida</option>
                                <option value="P">Para</option>
                                <option value="LMP">LMP</option>
                                <option value="SMK">Smoking</option>
                                <option value="HbAi">HbAi</option>
                                <option value="A1C">A1C</option>
                                <option value="FBS">FBS</option>
                                <option value="TG">TG</option>
                                <option value="LDL">LDL</option>
                                <option value="HDL">HDL</option>
                                <option value="TCHD">TCHD</option>
                                <option value="TCHL">TCHL</option>
                                <option value="EGFR">EGFR</option>
                                <option value="SCR">SCR (Cr)</option>
                                <option value="ACR">ACR</option>
                            </select>
                            <br>
                    </td>
                    <td><br><fmt:message key="eFormGenerator.inputNameMeasurementsCustom"/><br>
                        <input type="text" name="ExportMeasurementCustom" id="ExportMeasurementCustom"
                               style="width:50px;">
                        <br>
                    </td>
                    <td>
                        <br><fmt:message key="eFormGenerator.inputNameMeasurementsField"/><br>
                        <select name="ExportMeasurementField" id="ExportMeasurementField">
                            <option value="value"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonValue"/></option>
                            <option value="dateObserved"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonDateObserved"/></option>
                            <option value="comments"><fmt:message key="eFormGenerator.inputTypeMeasurementsFieldButtonComment"/></option>
                        </select>
                        <br>
                    </td>
                </tr>
            </table>
            <br>
            <span class='h3'><fmt:message key="eFormGenerator.inputDraw"/></span>
            <br>
            <span class='h4'><fmt:message key="eFormGenerator.inputDrawText"/></span>
            <br>
            - <fmt:message key="eFormGenerator.inputDrawTexthint"/><br>
            <br>
            <span class='h4'><fmt:message key="eFormGenerator.inputDrawCheckbox"/></span>
            <br>
            - <fmt:message key="eFormGenerator.inputDrawCheckboxhint"/><br>
            <br>
            <br><input type="button" data-gen-action="undo" value='<fmt:message key="eFormGenerator.inputDrawUndoButton"/>'><br>
            <br><fmt:message key="eFormGenerator.inputDrawhint"/><br>

        </div>

        <hr>
        <span class='h2'>6. <fmt:message key="eFormGenerator.tuning"/></span><a
            data-gen-action="show" data-gen-target="Section6"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section6"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section6">

            <input type="button" value='<fmt:message key="eFormGenerator.tuningShowButton"/>'
                   data-gen-action="toggleInputName"><br>
            <table style="text-align:center; border: 1px solid black;">
                <tr>
                    <td style="background-color:#dddddd;">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningNoneButton"/>'
                               data-gen-action="uncheckList" data-gen-target="InputChecklist"><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningAllButton"/>'
                               data-gen-action="checkList" data-gen-target="InputChecklist">
                    </td>
                    <td>
                        <span><fmt:message key="eFormGenerator.tuningUpButton"/></span><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningAlignButton"/>'
                               style="width:100px;" data-gen-action="alignInput" data-gen-target="top"><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningShiftButton"/> [alt]&uarr;'
                               style="width:100px;" data-gen-action="changeInput" data-gen-target="up" data-gen-amount="10"><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningNudgeButton"/> &uarr;'
                               style="width:100px;" data-gen-action="changeInput" data-gen-target="up" data-gen-amount="1">
                    </td>
                    <td style="background-color:#dddddd;">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningDeleteButton"/>'
                               Style="width:100px;" data-gen-action="deleteInput">
                    </td>
                </tr>
                <tr>
                    <td>
                        <span><fmt:message key="eFormGenerator.tuningLeft"/></span><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningAlignButton"/>'
                               style="width:50px;" data-gen-action="alignInput" data-gen-target="left">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningShiftButton"/>'
                               style="width:50px;" data-gen-action="changeInput" data-gen-target="left" data-gen-amount="10">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningNudgeButton"/>'
                               style="width:50px;" data-gen-action="changeInput" data-gen-target="left" data-gen-amount="1">
                    </td>
                    <td style="text-align:left;">
                        <ul id="InputList"
                            style="list-style-type:none; list-style: none; margin-left: 0; padding-left: 1em; text-indent: -1em"></ul>
                    </td>
                    <td>
                        <span><fmt:message key="eFormGenerator.tuningRight"/></span><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningNudgeButton"/>'
                               style="width:50px;" data-gen-action="changeInput" data-gen-target="right" data-gen-amount="1">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningShiftButton"/>'
                               style="width:50px;" data-gen-action="changeInput" data-gen-target="right" data-gen-amount="10">
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningAlignButton"/>'
                               style="width:50px;" data-gen-action="alignInput" data-gen-target="right">
                    </td>
                </tr>
                <tr>
                    <td style="background-color:#dddddd;">
                        <span><fmt:message key="eFormGenerator.tuningWidth"/></span><br>
                        <input type="button"
                               value='<fmt:message key="eFormGenerator.tuningIncreaseButton"/>  &uArr;+&rarr;'
                               style="width:120px;" data-gen-action="changeInput" data-gen-target="width" data-gen-amount="1"><br>
                        <input type="button"
                               value='<fmt:message key="eFormGenerator.tuningDecreaseButton"/>  &uArr;+&larr;'
                               style="width:120px;" data-gen-action="changeInput" data-gen-target="width" data-gen-amount="-1">
                    </td>
                    <td>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningNudgeButton"/> &darr;'
                               style="width:100px;" data-gen-action="changeInput" data-gen-target="down" data-gen-amount="1"><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningShiftButton"/> [alt]&darr;'
                               style="width:100px;" data-gen-action="changeInput" data-gen-target="down" data-gen-amount="10"><br>
                        <input type="button" value='<fmt:message key="eFormGenerator.tuningAlignButton"/>'
                               style="width:100px;" data-gen-action="alignInput" data-gen-target="bottom"><br>
                        <span><fmt:message key="eFormGenerator.tuningDown"/></span>
                    </td>
                    <td style="background-color:#dddddd;">
                        <span><fmt:message key="eFormGenerator.tuningHeight"/></span><br>
                        <input type="button"
                               value='<fmt:message key="eFormGenerator.tuningIncreaseButton"/> &uArr;+&darr;'
                               style="width:120px;" data-gen-action="changeInput" data-gen-target="height" data-gen-amount="1"><br>
                        <input type="button"
                               value='<fmt:message key="eFormGenerator.tuningDecreaseButton"/> &uArr;+&uarr;'
                               style="width:120px;" data-gen-action="changeInput" data-gen-target="height" data-gen-amount="-1">
                    </td>
                </tr>
            </table>

        </div>
        <hr>
        <span class='h2'>7. <fmt:message key="eFormGenerator.misc"/></span><a data-gen-action="show" data-gen-target="Section7"><fmt:message key="eFormGenerator.expand"/></a>/<a data-gen-action="hide" data-gen-target="Section7"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id="Section7">
            <p><span class="h2"><fmt:message key="eFormGenerator.miscMax"/></span><br>
                <input name="maximizeWindow" id="maximizeWindow" type="checkbox"><fmt:message key="eFormGenerator.miscMaxhint"/>
            </p>
            <p><span class="h2">Hide Headers/Footers on Print</span><br>
                <input name="removeHeadersFooters" id="removeHeadersFooters" type="checkbox">Removes headers/footers on
                print (so your OSCAR link isn't displayed on the printed eForm...)
            </p>
            <p><span class='h2'><fmt:message key="eFormGenerator.date"/></span><br>
                <input name="AddDate" id="AddDate" type="checkBox" checked><fmt:message key="eFormGenerator.dateDescription"/>
            </p>
            <p><span class='h2'><fmt:message key="eFormGenerator.miscCheckmarks"/></span><br>
                <input name="BlackBox" id="BlackBox" type="checkbox">
                <fmt:message key="eFormGenerator.BlackBox"/>
                <br>

                <input name="ScaleCheckmark" id="ScaleCheckmark" type="checkbox"><fmt:message key="eFormGenerator.miscCheckmarksScale"/><br>
                <input name="DefaultCheckmark" id="DefaultCheckmark" type="checkbox" style="display:none"><span
                        style="display:none"><fmt:message key="eFormGenerator.miscCheckmarksDraw"/></span>
            </p>
            <p class="${page.isIndivicaFaxEnabled() ? '' : 'eform-gen-hidden'}">
                <span class='h2'><fmt:message key="eFormGenerator.fax"/></span><br>
                <input name="includeFaxControl" id="includeFaxControl" type="checkBox"><fmt:message key="eFormGenerator.faxDescription"/><br>
                <fmt:message key="eFormGenerator.faxnumber"/>: <input type="text" name="faxno" id="faxno"
                                                                       style="width:200px;">
            </p>

            <div id='pdfOption' class="${page.isIndivicaPrintEnabled() ? '' : 'eform-gen-hidden'}">
                <p><span class='h2'><fmt:message key="eFormGenerator.PDFprint"/></span><br>
                    <input name="includePdfPrintControl" id="includePdfPrintControl" type="checkBox" checked>
                    <fmt:message key="eFormGenerator.includePDFprint"/>
                </p>
            </div>
            <div id='ticklerOptions'>
                <p><span class='h2'>Tickler Options</span><br>
                    <input name="includeTicklerControl" id="includeTicklerControl" type="checkBox">
                    Include automatic ticklers (requires PDF print)<br>
                    Priority
                    <select name="tickler_priority" id="tickler_priority">
                        <option value="Normal">Normal</option>
                        <option value="High">High</option>
                        <option value="Low">Low</option>
                    </select><br>
                    Assign to
                    <select name="tickler_send_to" id="tickler_send_to">
                        <option value="doctor_provider_no">Patients MRP</option>
                        <option value="current_user_id">Current User</option>
                    </select><br>
                    Due in
                    <select name="tickler_weeks" id="tickler_weeks">
                        <option value="6">6 weeks</option>
                        <option value="1">1 week</option>
                        <option value="2">2 weeks</option>
                        <option value="3">3 weeks</option>
                        <option value="4">4 weeks</option>
                        <option value="8">2 months</option>
                        <option value="12">3 months</option>
                        <option value="16">4 months</option>
                        <option value="24">6 months</option>
                        <option value="36">9 months</option>
                        <option value="52">1 year</option>
                    </select>&nbsp;&nbsp;allow end user to adjust<input name="endUserTicklerWeekAdj"
                                                                        id="endUserTicklerWeekAdj" type="checkBox">
                    <br>
                    Tickler message <input type="text" name="tickler_message" id="tickler_message" style="width:200px;">
                    <br>
                    (leave blank to have the message read "Check for results of [subject] ordered [today]") <br>
                </p>
            </div>

        </div>
        <hr>
        <span class='h2'>8. <fmt:message key="eFormGenerator.generate"/></span><a
            data-gen-action="show" data-gen-target="Section8"><fmt:message key="eFormGenerator.expand"/></a>/<a
            data-gen-action="hide" data-gen-target="Section8"><fmt:message key="eFormGenerator.collapse"/></a>
        <div id='Section8'>
            <!-- Inject the html to the eForm window -->
            <input name="loadHTMLButton" id="loadHTMLButton" type="button"
                   value='<fmt:message key="eFormGenerator.generateLoadButton"/>' data-gen-action="injectHtml">
            <input name="reset" id="reset" type="button"
                   value='<fmt:message key="eFormGenerator.generateResetButton"/>' data-gen-action="resetAll">
            <input name="save" id="save" type="button" value='<fmt:message key="eFormGenerator.generateSaveButton"/>'
                   data-gen-action="saveLayout">
            <input name="restore" id="restore" type="button"
                   value='<fmt:message key="eFormGenerator.generateRestoreSaveButton"/>' data-gen-action="restoreSaved">
            <p>- <fmt:message key="eFormGenerator.generatehint1"/>
                <br>- <fmt:message key="eFormGenerator.generatehint2"/>
                <br>- <fmt:message key="eFormGenerator.generatehint3"/>
                <br>- <fmt:message key="eFormGenerator.generatehint4"/>
            </p>

        </div>

    </div>
</form>

<!--  Drawing code: start -->
<div id="preview" style="position: absolute; left: 0px; top: 0px;"></div>
<div id="myCanvas" style="position: absolute; left: 0px; top: 0px;"></div>

</div>
</body>
</html>
