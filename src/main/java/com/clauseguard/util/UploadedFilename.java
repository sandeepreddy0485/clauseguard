package com.clauseguard.util;

public final class UploadedFilename {
    private UploadedFilename() {
    }

    public static String sanitize(String filename) {
        String basename = PiiRedactor.redact(filename).replace('\\', '/');
        basename = basename.substring(basename.lastIndexOf('/') + 1).trim();
        if (basename.isEmpty() || basename.length() > 255) {
            throw new IllegalArgumentException("Filename must be between 1 and 255 characters");
        }
        return basename;
    }
}
