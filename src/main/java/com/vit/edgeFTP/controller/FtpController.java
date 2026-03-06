package com.vit.edgeFTP.controller;

import com.vit.edgeFTP.service.FtpService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/ftp")
public class FtpController {

    private final FtpService ftpService;

    public FtpController(FtpService ftpService) {
        this.ftpService = ftpService;
    }

    // 1. Upload API
    @PostMapping("/upload")
    public ResponseEntity<String> uploadFile(
            @RequestHeader("X-Ftp-Path") String remotePath,
            @RequestParam("file") MultipartFile file) {
        try {
            ftpService.uploadFile(remotePath, file);
            return ResponseEntity.ok("File uploaded successfully and logged in DB.");
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Upload failed: " + e.getMessage());
        }
    }

    @PostMapping(value = "/detect", produces = MediaType.IMAGE_JPEG_VALUE)
    public ResponseEntity<byte[]> processAndReturnImage(@RequestHeader("X-Ftp-Path") String remotePath, @RequestParam("file") MultipartFile file) {
        try {
            byte[] processedImageBytes = ftpService.processImageViaPython(remotePath,file);
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .body(processedImageBytes);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.internalServerError().build();
        }
    }

    // 2. Download Image API
    @GetMapping("/download/image")
    public ResponseEntity<byte[]> downloadImage(@RequestHeader("X-File-Path") String fullFilePath) {
        try {
            byte[] imageBytes = ftpService.downloadFile(fullFilePath);

            // Dynamically guess content type or default to PNG/JPEG
            String contentType = "image/jpeg";
            if(fullFilePath.endsWith(".png")) contentType = "image/png";

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"image\"")
                    .body(imageBytes);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    // 3. Download Folder as Zip API
    @GetMapping("/download/zip")
    public ResponseEntity<byte[]> downloadFolderZip(@RequestHeader("X-Folder-Path") String folderPath) {
        try {
            byte[] zipBytes = ftpService.downloadFolderAsZip(folderPath);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"archive.zip\"")
                    .body(zipBytes);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}
