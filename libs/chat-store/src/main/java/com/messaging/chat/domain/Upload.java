package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A file the client uploads directly to object storage with a pre-signed URL. It becomes usable as an
 * attachment only once READY.
 */
@Entity
@Table(schema = "chat", name = "uploads")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Upload extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "object_key", nullable = false, length = 512, updatable = false)
    private String objectKey;

    @Column(nullable = false, length = 128)
    private String mime;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UploadStatus status;

    private Integer width;

    private Integer height;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "thumb_key", length = 512)
    private String thumbKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public Upload(UUID id, UUID ownerId, String objectKey, String mime, long sizeBytes, Instant now) {
        this.id = id;
        this.ownerId = ownerId;
        this.objectKey = objectKey;
        this.mime = mime;
        this.sizeBytes = sizeBytes;
        this.status = UploadStatus.PENDING;
        this.createdAt = now;
    }

    public void markReady(String verifiedMime, long verifiedSize, Integer width, Integer height,
                          Integer durationMs, String thumbKey, Instant now) {
        this.mime = verifiedMime;
        this.sizeBytes = verifiedSize;
        this.width = width;
        this.height = height;
        this.durationMs = durationMs;
        this.thumbKey = thumbKey;
        this.status = UploadStatus.READY;
        this.completedAt = now;
    }

    public void reject(Instant now) {
        this.status = UploadStatus.REJECTED;
        this.completedAt = now;
    }
}
