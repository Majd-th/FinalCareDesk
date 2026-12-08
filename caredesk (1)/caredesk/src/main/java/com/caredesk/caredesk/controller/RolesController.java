package com.caredesk.caredesk.controller;

import com.caredesk.caredesk.dto.RolesDto;
import com.caredesk.caredesk.service.RolesService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Administrator endpoints for role lookup and custom role management. */
@RestController
@RequestMapping("/api/roles")
public class RolesController {
    private final RolesService rolesService;

    public RolesController(RolesService rolesService) {
        this.rolesService = rolesService;
    }

    /** Creates a custom role with a server-assigned ID. */
    @PostMapping
    public RolesDto.Response create(@Valid @RequestBody RolesDto.WriteRequest request) {
        return rolesService.create(request.name());
    }

    /** Lists built-in and custom roles. */
    @GetMapping
    public List<RolesDto.Response> findAll() {
        return rolesService.findAll();
    }

    /** Looks up a role by its stable ID. */
    @GetMapping("/{id}")
    public RolesDto.Response findById(@PathVariable Integer id) {
        return rolesService.findById(id);
    }

    /** Looks up a role by its stored name. */
    @GetMapping("/search")
    public RolesDto.Response findByName(@RequestParam String name) {
        return rolesService.findByName(name);
    }

    /** Renames a custom role or returns an unchanged role for a no-op update. */
    @PutMapping("/{id}")
    public RolesDto.Response update(
            @PathVariable Integer id,
            @Valid @RequestBody RolesDto.WriteRequest request) {
        return rolesService.update(id, request.name());
    }

    /** Deletes a custom role. Built-in roles are protected. */
    @DeleteMapping("/{id}")
    public void delete(@PathVariable Integer id) {
        rolesService.delete(id);
    }
}
