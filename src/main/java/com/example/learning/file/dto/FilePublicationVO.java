package com.example.learning.file.dto;

import com.example.learning.file.entity.StoredFile;

public record FilePublicationVO(Long fileId, StoredFile.Visibility visibility, String publicUrl) {
}
