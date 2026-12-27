package com.clauseguard.service;

import java.util.UUID;

public record UploadResult(UUID documentId, String filename, String type, int rowsStored) {
}
