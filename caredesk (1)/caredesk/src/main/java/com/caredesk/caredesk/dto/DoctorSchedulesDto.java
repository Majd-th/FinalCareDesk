package com.caredesk.caredesk.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.DayOfWeek;
import java.time.LocalTime;

public class DoctorSchedulesDto {
    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    @Schema(name = "DoctorScheduleRequest")
    public static class Request {
        @NotNull @Positive private Long doctorId;
        @NotNull private DayOfWeek dayOfWeek;
        @NotNull private LocalTime startTime;
        @NotNull private LocalTime endTime;
    }
    @Data @NoArgsConstructor @AllArgsConstructor @Builder
    @Schema(name = "DoctorScheduleResponse")
    public static class Response {
        private Long id;
        private Long doctorId;
        private String dayOfWeek;
        private LocalTime startTime;
        private LocalTime endTime;
    }
}


