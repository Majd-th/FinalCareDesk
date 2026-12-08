package com.caredesk.caredesk.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "medical_notes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MedicalNotes {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true)
    private Appointments appointment;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String diagnosis;

    @Column(columnDefinition = "TEXT")
    private String prescription;
}
