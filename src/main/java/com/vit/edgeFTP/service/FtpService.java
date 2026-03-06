package com.vit.edgeFTP.service;

import com.vit.edgeFTP.entity.FileAuditLog;
import com.vit.edgeFTP.repository.FileAuditRepository;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class FtpService {

    private final FileAuditRepository auditRepository;
    Logger logger = LoggerFactory.getLogger(FtpService.class);
    @Value("${ftp.server.address}")
    private String server;
    @Value("${ftp.server.port}")
    private int port;
    @Value("${ftp.username}")
    private String username;
    @Value("${ftp.password}")
    private String password;

    public FtpService(FileAuditRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    private FTPClient connect() throws IOException {
        FTPClient ftpClient = new FTPClient();
        ftpClient.connect(server, port);
        ftpClient.login(username, password);
        logger.info("User name: " + username + " Password :" + password);
        logger.info("FtpClient reply :" + ftpClient.getReplyString());
        ftpClient.enterLocalPassiveMode();
        ftpClient.setFileType(FTP.BINARY_FILE_TYPE);
        logger.info("Current working directory: " + ftpClient.printWorkingDirectory());
        return ftpClient;
    }

    // 1. Upload File
    public void uploadFile(String remoteDirPath, MultipartFile file) throws IOException {
        FTPClient ftpClient = connect();
        try {

            boolean dirExists = ftpClient.changeWorkingDirectory(remoteDirPath);

            if (!dirExists) {
                createDirectoryTree(ftpClient, remoteDirPath);
            }

            try (InputStream inputStream = file.getInputStream()) {
                boolean done = ftpClient.storeFile(file.getOriginalFilename(), inputStream);

                if (!done) {
                    String serverReply = ftpClient.getReplyString();
                    throw new IOException("Failed to upload file. Server replied: " + serverReply);
                }
            }

            FileAuditLog log = new FileAuditLog();
            log.setFileName(file.getOriginalFilename());
            log.setRemotePath(remoteDirPath);
            log.setUploadTime(LocalDateTime.now());
            auditRepository.save(log);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (ftpClient.isConnected()) {
                ftpClient.logout();
                ftpClient.disconnect();
            }
        }
    }

    /**
     * Helper: Recursively creates a directory tree on the FTP server.
     * Example: if path is "/data/files/images", it ensures "data", then "files", then "images" exist.
     */
    private void createDirectoryTree(FTPClient ftpClient, String dirPath) throws IOException {
        // A. Reset to root to ensure we start clean
        ftpClient.changeWorkingDirectory("/");

        // B. Handle paths with or without leading slashes
        String[] pathElements = dirPath.split("/");

        for (String singleDir : pathElements) {
            if (!singleDir.isEmpty()) {
                // Try to enter directory
                boolean existed = ftpClient.changeWorkingDirectory(singleDir);

                if (!existed) {
                    // If not found, create it
                    boolean created = ftpClient.makeDirectory(singleDir);
                    if (created) {
                        // Enter the new directory
                        ftpClient.changeWorkingDirectory(singleDir);
                    } else {
                        throw new IOException("Could not create directory: " + singleDir +
                                ". Server replied: " + ftpClient.getReplyString());
                    }
                }
            }
        }
    }

    // 2. Download Single File (Image)
    public byte[] downloadFile(String fullPath) throws IOException {
        FTPClient ftpClient = connect();
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            boolean success = ftpClient.retrieveFile(fullPath, outputStream);
            if (!success) throw new IOException("File not found or failed to retrieve.");
            return outputStream.toByteArray();
        } finally {
            ftpClient.logout();
            ftpClient.disconnect();
        }
    }

    // 3. Zip Folder
    public byte[] downloadFolderAsZip(String remoteFolderPath) throws IOException {
        FTPClient ftpClient = connect();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos)) {

            if (!ftpClient.changeWorkingDirectory(remoteFolderPath)) {
                throw new IOException("Remote directory not found: " + remoteFolderPath);
            }

            FTPFile[] files = ftpClient.listFiles();

            for (FTPFile file : files) {
                if (file.isFile()) {

                    ZipEntry zipEntry = new ZipEntry(file.getName());
                    zos.putNextEntry(zipEntry);

                    ftpClient.retrieveFile(file.getName(), zos);
                    zos.closeEntry();
                }
            }
            zos.finish();
            return baos.toByteArray();
        } finally {
            ftpClient.logout();
            ftpClient.disconnect();
        }
    }


    public byte[] processImageViaPython(String remotePath, MultipartFile file) throws Exception {
        Path tempDir = Files.createTempDirectory("anpr_");
        Path inputPath = tempDir.resolve("input_" + UUID.randomUUID() + ".jpg");
        Path outputPath = tempDir.resolve("output_" + UUID.randomUUID() + ".jpg");

        try {
            uploadFile(remotePath, file);
            file.transferTo(inputPath.toFile());

            ProcessBuilder processBuilder = new ProcessBuilder(
                    "python", "predict.py", inputPath.toString(), outputPath.toString()
            );

            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();


            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println("Python Output: " + line);
            }

            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new RuntimeException("Python script failed with exit code: " + exitCode);
            }
//            InputStream fileInputStream = new ByteArrayInputStream(Files.readAllBytes(outputPath));
            return Files.readAllBytes(outputPath);

        } finally {
            Files.deleteIfExists(inputPath);
            Files.deleteIfExists(outputPath);
            Files.deleteIfExists(tempDir);
        }
    }
}
