package com.saas.permissions.project.api.project;

import org.springframework.http.HttpStatus;
import org.springframework.util.unit.DataSize;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Refuses a project import over the size limit before its body is read. An interceptor runs before Spring reads the
 * body to call the controller, so a large file is turned away by its {@code Content-Length} alone, unparsed.
 *
 * <p>
 * A body sent without {@code Content-Length} (in chunks) is refused too: its size is only known after reading it all.
 * Browsers, Postman and curl always send the header with a file.
 */
@RequiredArgsConstructor
class ImportSizeLimitInterceptor implements HandlerInterceptor {

    private final DataSize maxSize;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        long length = request.getContentLengthLong();

        if (length < 0) {
            throw new ResponseStatusException(HttpStatus.LENGTH_REQUIRED, "Content-Length is required");
        }

        if (length > maxSize.toBytes()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "Project file over the limit of " + maxSize.toKilobytes() + " KB");
        }

        return true;
    }
}
