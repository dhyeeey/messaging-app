package com.messaging.chat.domain;

import com.messaging.chat.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Links a READY upload to a message. Media metadata is copied from the upload so reading a message
 * never needs the uploads table.
 */
@Entity
@Table(schema = "chat", name = "attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attachment extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false, updatable = false)
    private UUID conversationId;

    @Column(name = "message_id", nullable = false, updatable = false)
    private UUID messageId;

    @Column(name = "upload_id", nullable = false, updatable = false)
    private UUID uploadId;

    @Column(name = "object_key", nullable = false, length = 512, updatable = false)
    private String objectKey;

    @Column(nullable = false, length = 128, updatable = false)
    private String mime;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(updatable = false)
    private Integer width;

    @Column(updatable = false)
    private Integer height;

    @Column(name = "duration_ms", updatable = false)
    private Integer durationMs;

    @Column(name = "thumb_key", length = 512, updatable = false)
    private String thumbKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Attachment(UUID id, UUID conversationId, UUID messageId, Upload upload, Instant now) {
        if (upload.getStatus() != UploadStatus.READY) {
            throw new IllegalStateException("Upload " + upload.getId() + " is not READY");
        }
        this.id = id;
        this.conversationId = conversationId;
        this.messageId = messageId;
        this.uploadId = upload.getId();
        this.objectKey = upload.getObjectKey();
        this.mime = upload.getMime();
        this.sizeBytes = upload.getSizeBytes();
        this.width = upload.getWidth();
        this.height = upload.getHeight();
        this.durationMs = upload.getDurationMs();
        this.thumbKey = upload.getThumbKey();
        this.createdAt = now;
    }
}
