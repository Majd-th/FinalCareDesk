package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.service.UsersService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Provides the minimal active-doctor directory used by staff scheduling workflows. */
@RestController
public class DoctorDirectoryController {
    private final UsersService users;

    public DoctorDirectoryController(UsersService users) {
        this.users = users;
    }

    /** Returns active doctors' user IDs and display names without staff contact details. */
    @GetMapping("/api/doctor-directory")
    public List<UserDto.DoctorDirectoryEntry> findDoctors() {
        return users.findDoctorDirectory();
    }
}
