package com.c0nnect.nutripick.global.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.OffsetDateTime;

@MappedSuperclass
public abstract class TimeStampEntity {
        @UpdateTimestamp
        @ColumnDefault("CURRENT_TIMESTAMP")
        @Column(name = "updated_at", nullable = false)
        protected OffsetDateTime updatedAt;

        public void touch() {
            this.updatedAt = OffsetDateTime.now();
        }

        public OffsetDateTime getUpdatedAt(){
                return updatedAt;
        }
}

