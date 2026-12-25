/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.OutputStream;

import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.apache.xml.security.c14n.CanonicalizationException;
import org.apache.xml.security.c14n.InvalidCanonicalizerException;
import org.apache.xml.security.exceptions.Base64DecodingException;
import org.apache.xml.security.signature.XMLSignatureByteInput;
import org.apache.xml.security.signature.XMLSignatureInput;
import org.apache.xml.security.transforms.TransformSpi;
import org.apache.xml.security.transforms.TransformationException;
import org.xml.sax.SAXException;

/**
 * This class implements a custom transformation for handling attachment ciphertext in XML signatures.
 * It extends the {@link TransformSpi} class from the Apache XML Security library.
 * 
 * <p/>
 * 
 * This transformation is part of the OASIS WSS (Web Services Security) SwA (SOAP with Attachments) 
 * Profile 1.1 and is used to process attachments in a secure manner.</p>
 * 
 * <p/>
 * 
 * The transformation URI is {@link #TRANSFORM_ATTACHMENT_CIPHERTEXT}.
 */
public class TransformAttachmentCiphertext extends TransformSpi {

	public static final String TRANSFORM_ATTACHMENT_CIPHERTEXT = 
			"http://docs.oasis-open.org/wss/oasis-wss-SwAProfile-1.1#Attachment-Ciphertext-Transform";

	/**
	 * @see org.apache.xml.security.transforms.TransformSpi#engineGetURI()
	 */
	@Override
	public String engineGetURI() {
		return TRANSFORM_ATTACHMENT_CIPHERTEXT;
	}

	/**
	 * @see org.apache.xml.security.transforms.TransformSpi#enginePerformTransform(org.apache.xml.security.signature.XMLSignatureInput,
	 *      java.io.OutputStream, Element, String, boolean)
	 */
	@Override
	protected XMLSignatureInput enginePerformTransform(XMLSignatureInput input,
			OutputStream os, Element transformObject, String baseURI, boolean secureValidation) throws IOException,
			CanonicalizationException, InvalidCanonicalizerException,
			TransformationException, ParserConfigurationException, SAXException {
		
		if (input.hasUnprocessedInput() || input.isNodeSet()) {
			if (os == null) {
				byte[] contentBytes = input.getBytes();
				XMLSignatureByteInput output = new XMLSignatureByteInput(contentBytes);
				return output;
			}

			if (input instanceof XMLSignatureByteInput || input.isNodeSet()) {
				os.write(input.getBytes());
			} else {
				try {
					org.apache.xml.security.utils.Base64.decode(new BufferedInputStream(input.getUnprocessedInput()), os);
				} catch (Base64DecodingException e) {
					throw new IOException("Unable to decode real octet stream", e);
				}
			}

			XMLSignatureByteInput output = new XMLSignatureByteInput(new byte[] {});
			output.setOutputStream(os);
			return output;
		}
		return input;
	}

}
