package com.caredesk.caredesk.exception;

public class InvalidAppointmentStatusException extends IllegalArgumentException {
    public InvalidAppointmentStatusException() {
        super("Invalid appointment status. Supported statuses are SCHEDULED, COMPLETED, and CANCELLED.");
    }
}
