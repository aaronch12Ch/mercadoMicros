package com.app.mediaservice.service;

import com.app.mediaservice.exception.ApiException;
import com.app.mediaservice.repository.LetterRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LetterService {

    private static final Logger log = LoggerFactory.getLogger(LetterService.class);

    private final LetterRepository letters;
    private final ObjectStorage storage;

    LetterService(LetterRepository letters, ObjectStorage storage) {
        this.letters = letters;
        this.storage = storage;
    }

    public List<LetterRepository.Letter> all() {
        return letters.all();
    }

    public void upload(MultipartFile file, LetterRepository.OwnerType ownerType, long ownerId, String signer, LocalDate signedOn, long userId) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException unreadable) {
            throw invalid();
        }
        // El tipo se decide por los primeros bytes, no por el nombre ni por lo que diga el navegador.
        var type = type(content);
        // Fuera de images/, que es lo único público del bucket.
        var key = "documents/letters/" + ownerType + "/" + ownerId + "/" + UUID.randomUUID();
        storage.put(key, type, new ByteArrayInputStream(content), content.length);
        letters.add(ownerType, ownerId, key, type, signer, signedOn, userId);
    }

    public Download file(long id, long userId) {
        var stored = letters.find(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No existe."));
        // Queda constancia de quién abrió cada carta.
        log.info("event=letter_downloaded letterId={} userId={}", id, userId);
        return new Download(stored.contentType(), storage.get(stored.objectKey()));
    }

    private static String type(byte[] content) {
        if (starts(content, '%', 'P', 'D', 'F')) {
            return "application/pdf";
        }
        if (starts(content, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (starts(content, 0x89, 'P', 'N', 'G')) {
            return "image/png";
        }
        throw invalid();
    }

    private static boolean starts(byte[] content, int... prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((content[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "Sube la carta en PDF, JPG o PNG.");
    }

    public record Download(String contentType, byte[] content) {
    }
}
