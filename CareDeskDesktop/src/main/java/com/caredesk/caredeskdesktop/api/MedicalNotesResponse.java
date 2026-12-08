package com.caredesk.caredeskdesktop.api;

public record MedicalNotesResponse(
        Long noteId,
        Long appointmentId,
        String diagnosis,
        String prescription,
        String newStatus
){
}