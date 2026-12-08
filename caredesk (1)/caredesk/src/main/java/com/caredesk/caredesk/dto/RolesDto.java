package com.caredesk.caredesk.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** JSON contracts for administrator role management. */
public final class RolesDto {
    private RolesDto() {}

    /** A role name supplied by the client. Role IDs are assigned by the server. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WriteRequest(@NotBlank @Size(max = 255) String name) {}

    /** The stable role ID and its current name. */
    public record Response(int id, String name) {}
}
