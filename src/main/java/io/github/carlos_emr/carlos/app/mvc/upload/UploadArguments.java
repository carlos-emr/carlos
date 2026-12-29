/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Arrays;

import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.form.FormClass;

/**
 * Tells which handlers take uploaded files.
 *
 * @since 2026-12-29
 */
public final class UploadArguments {

    private UploadArguments() {
    }

    /** Whether a handler has an argument for a file or for several, by itself or in its form object. */
    public static boolean isTakingFiles(HandlerMethod handler) {
        return Arrays.stream(handler.getMethodParameters()).anyMatch(UploadArguments::isForFiles);
    }

    private static boolean isForFiles(MethodParameter argument) {
        return argument.hasParameterAnnotation(ModelAttribute.class)
                ? FormClass.fieldTypes(argument.getParameterType()).anyMatch(UploadArguments::isFile)
                : isFile(ResolvableType.forMethodParameter(argument));
    }

    /** {@code MultipartFile} or {@code List<MultipartFile>}. */
    private static boolean isFile(ResolvableType type) {
        return (type.hasGenerics() ? type.getGeneric() : type).resolve() == MultipartFile.class;
    }
}
