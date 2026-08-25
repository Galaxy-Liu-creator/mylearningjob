package com.example.learning.file.controller;

import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.StoredFileService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** 仅服务端显式发布的被动图片可匿名读取。 */
@RestController
@RequestMapping("/api/public/files")
public class PublicFileController {

    private final StoredFileService storedFileService;

    public PublicFileController(StoredFileService storedFileService) {
        this.storedFileService = storedFileService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> downloadPublishedImage(@PathVariable Long id) {
        StoredFileService.Downloadable downloadable = storedFileService.downloadPublicImage(id);
        StoredFile metadata = downloadable.metadata();
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(metadata.getOriginalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().mustRevalidate())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .contentType(MediaType.parseMediaType(metadata.getDetectedMediaType()))
                .contentLength(metadata.getSizeBytes())
                .body(downloadable.resource());
    }
}
