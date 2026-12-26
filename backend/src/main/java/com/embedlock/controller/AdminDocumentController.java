package com.embedlock.controller;

import com.embedlock.dto.UpdatePermissionsRequest;
import com.embedlock.security.AuthenticatedUser;
import com.embedlock.service.DocumentPermissionService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/documents")
public class AdminDocumentController {
    private final DocumentPermissionService permissionService;

    public AdminDocumentController(DocumentPermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @PatchMapping("/{documentId}/permissions")
    public DocumentPermissionService.PermissionUpdate updatePermissions(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID documentId,
            @Valid @RequestBody UpdatePermissionsRequest request) {
        return permissionService.updateDocumentPermissions(actor, documentId, request.allowedRoles());
    }

    @GetMapping("/permission-audit")
    public List<DocumentPermissionService.PermissionChange> permissionAudit(
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return permissionService.recentChanges(actor);
    }
}
