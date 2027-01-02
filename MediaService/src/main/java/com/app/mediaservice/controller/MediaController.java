package com.app.mediaservice.controller;

import com.app.mediaservice.service.ImageService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class MediaController {

    private final ImageService images;

    MediaController(ImageService images) {
        this.images = images;
    }

    /**
     * @param file imagen.
     * @param token quién la sube.
     * @return su dirección pública.
     */
    @PostMapping(path = "/api/v1/media/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'WORKER')")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, String> upload(@RequestPart("file") MultipartFile file, @AuthenticationPrincipal Jwt token) {
        return Map.of("url", images.upload(file, Long.parseLong(token.getSubject())));
    }
}
