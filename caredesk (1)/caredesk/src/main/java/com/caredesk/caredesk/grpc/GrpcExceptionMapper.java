
package com.caredesk.caredesk.grpc;

import com.caredesk.caredesk.exception.ConflictException;
import com.caredesk.caredesk.exception.InvalidScheduleException;
import com.caredesk.caredesk.exception.ResourceNotFoundException;

import io.grpc.Status;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

/** Translates service and authorization failures to gRPC statuses. */
public final class GrpcExceptionMapper {

    private GrpcExceptionMapper() {
    }

    public static Status toStatus(Throwable exception) {

        if (exception instanceof AccessDeniedException) {
            return Status.PERMISSION_DENIED
                    .withDescription("You are not authorized to perform this action.");
        }

        if (exception instanceof ResourceNotFoundException) {
            return Status.NOT_FOUND
                    .withDescription(exception.getMessage());
        }

        if (exception instanceof ConflictException.StaleVersion
                || exception instanceof OptimisticLockingFailureException) {
            return Status.ABORTED.withDescription("Appointment changed. Refresh and try again.");
        }

        if (exception instanceof ConflictException.InvalidState) {
            return Status.FAILED_PRECONDITION.withDescription(exception.getMessage());
        }

        if (exception instanceof ConflictException
                || exception instanceof DataIntegrityViolationException) {
            return Status.ALREADY_EXISTS
                    .withDescription(exception instanceof ConflictException
                            ? exception.getMessage()
                            : "The requested operation conflicts with existing data.");
        }

        if (exception instanceof InvalidScheduleException
                || exception instanceof IllegalArgumentException) {
            return Status.INVALID_ARGUMENT
                    .withDescription(exception.getMessage());
        }

        return Status.INTERNAL
                .withDescription("An unexpected server error occurred.");
    }
}
