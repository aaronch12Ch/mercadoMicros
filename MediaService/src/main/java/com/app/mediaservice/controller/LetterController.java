package com.app.mediaservice.controller;

import com.app.mediaservice.exception.ApiException;
import com.app.mediaservice.repository.LetterRepository;
import com.app.mediaservice.service.LetterService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Solo el administrador sube y ve las cartas: llevan nombre y firma. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
public class LetterController {

    private final LetterService letters;

    LetterController(LetterService letters) {
        this.letters = letters;
    }

    /** @return las cartas. */
    @GetMapping("/api/v1/media/letters")
    List<LetterRepository.Letter> list() {
        return letters.all();
    }

    /**
     * Sube la carta firmada de un local o mercado.
     * @param file archivo.
     * @param ownerType local o mercado.
     * @param ownerId su id.
     * @param signer quién firmó.
     * @param signedOn fecha de la firma.
     * @param token quién la sube.
     */
    @PostMapping(path = "/api/v1/media/letters", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void upload(@RequestPart("file") MultipartFile file, @RequestParam LetterRepository.OwnerType ownerType,
            @RequestParam long ownerId, @RequestParam String signer,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate signedOn,
            @AuthenticationPrincipal Jwt token) {
        if (signer.isBlank() || signer.length() > 120 || signedOn.isAfter(LocalDate.now().plusDays(1))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Revisa quién firmó y la fecha.");
        }
        letters.upload(file, ownerType, ownerId, signer.strip(), signedOn, Long.parseLong(token.getSubject()));
    }

    /**
     * @param letterId carta.
     * @param token quién la descarga.
     * @return el archivo, sin guardarse en caché.
     */
    @GetMapping("/api/v1/media/letters/{letterId}/file")
    ResponseEntity<byte[]> file(@PathVariable long letterId, @AuthenticationPrincipal Jwt token) {
        var letter = letters.file(letterId, Long.parseLong(token.getSubject()));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(letter.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("carta-" + letterId).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(letter.content());
    }
}
