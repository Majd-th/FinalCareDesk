package com.caredesk.caredesk.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "face_enrollments")
@Getter
@Setter
@NoArgsConstructor
public class FaceEnrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private Users user;

    @Column(name = "compreface_subject_id", nullable = false, unique = true)
    private UUID comprefaceSubjectId;

    @Column(name = "enrolled_at", nullable = false)
    private OffsetDateTime enrolledAt;
}