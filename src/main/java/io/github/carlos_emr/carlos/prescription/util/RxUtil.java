/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.prescription.util;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

import java.awt.image.BufferedImage;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.utility.MiscUtils;


public class RxUtil {

    public static String trimSpecial(Drug rx) {
        return io.github.carlos_emr.carlos.prescript.util.RxUtil.renewalDirections(rx);
    }

    public static BufferedImage getWaterMarkImage(String text) {

        int width = 200;
        int height = 100;

        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = img.createGraphics();

        String[] lines = text.split("\n");
        height = g.getFontMetrics().getHeight() * lines.length + 20;
        FontMetrics fm = g.getFontMetrics();
        for (String line : lines) {
            if (width < fm.stringWidth(line)) {
                width = fm.stringWidth(line);
            }
        }

        img = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        g = img.createGraphics();


        // white background
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);

        // draw black circle around clock
        g.setColor(new Color(230, 230, 230));

        fm = g.getFontMetrics();

        int y = 10; //; ((height - fm.getHeight()) / 2) + fm.getDescent();
        //g.setTransform(AffineTransform.getRotateInstance(Math.toRadians(-45), 150, y));
        //g.drawString(text, x, y);
        for (String line : text.split("\n")) {
            int x = (width - fm.stringWidth(line)) / 2;
            g.drawString(line, x, y += g.getFontMetrics().getHeight());
        }

        g.dispose();
        return img;
    }


}
