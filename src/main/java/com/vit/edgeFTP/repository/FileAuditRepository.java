package com.vit.edgeFTP.repository;

import com.vit.edgeFTP.entity.FileAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FileAuditRepository extends JpaRepository<FileAuditLog, Long> {
}
