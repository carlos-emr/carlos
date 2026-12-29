/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;
import org.springframework.web.multipart.MultipartException;

/**
 * A form was not accepted, or a handler asked for its files and one of them was not. The user gets the
 * reasons with status 400, unless the controller has an {@code @ExceptionHandler} that shows them on a
 * page of its own.
 *
 * @since 2026-12-29
 */
public final class UploadRefusedException extends MultipartException implements ErrorResponse {

    private static final long serialVersionUID = 1L;

    private final transient List<UploadRefusal> refusals;

    /** @param refusals at least one reason */
    public UploadRefusedException(List<UploadRefusal> refusals) {
        super("The uploaded form was refused");
        this.refusals = List.copyOf(refusals);
    }

    /** At least one reason. */
    public List<UploadRefusal> refusals() {
        return refusals;
    }

    @Override
    public HttpStatusCode getStatusCode() {
        return HttpStatus.BAD_REQUEST;
    }

    @Override
    public ProblemDetail getBody() {
        return ProblemDetail.forStatus(getStatusCode());
    }
}
