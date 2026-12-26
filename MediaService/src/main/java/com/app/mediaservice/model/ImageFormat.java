package com.app.mediaservice.model;

import java.util.Arrays;
import java.util.Optional;

/** El formato se reconoce por el contenido; el nombre y el tipo que manda el navegador no cuentan. */
public enum ImageFormat {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
    AVIF("avif", "image/avif");

    private final String extension;
    private final String contentType;

    ImageFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() {
        return extension;
    }

    public String contentType() {
        return contentType;
    }

    public static Optional<ImageFormat> of(byte[] start) {
        if (matches(start, 0, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(JPEG);
        }
        if (matches(start, 0, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')) {
            return Optional.of(PNG);
        }
        if (matches(start, 0, 'R', 'I', 'F', 'F') && matches(start, 8, 'W', 'E', 'B', 'P')) {
            return Optional.of(WEBP);
        }
        if (matches(start, 4, 'f', 't', 'y', 'p', 'a', 'v', 'i', 'f')
                || matches(start, 4, 'f', 't', 'y', 'p', 'a', 'v', 'i', 's')) {
            return Optional.of(AVIF);
        }
        return Optional.empty();
    }

    private static boolean matches(byte[] data, int offset, int... expected) {
        var wanted = new byte[expected.length];
        for (int i = 0; i < expected.length; i++) {
            wanted[i] = (byte) expected[i];
        }
        return data.length >= offset + wanted.length
                && Arrays.equals(data, offset, offset + wanted.length, wanted, 0, wanted.length);
    }
}
