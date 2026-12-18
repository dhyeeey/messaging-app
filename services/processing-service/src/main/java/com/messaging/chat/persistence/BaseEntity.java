package com.messaging.chat.persistence;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.Objects;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Persistable;

/**
 * Base for entities whose ids are assigned by the application (UUIDv7 or composite keys). Implementing
 * {@link Persistable} lets Spring Data call {@code persist} for new entities instead of {@code merge},
 * which would issue a SELECT first. Equality is by id only.
 */
@MappedSuperclass
public abstract class BaseEntity<ID> implements Persistable<ID> {

    @Transient
    private boolean newEntity = true;

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newEntity = false;
    }

    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || Hibernate.getClass(this) != Hibernate.getClass(other)) {
            return false;
        }
        ID id = getId();
        return id != null && Objects.equals(id, ((BaseEntity<?>) other).getId());
    }

    @Override
    public final int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
