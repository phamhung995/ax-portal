package com.furelise.skillmanagement.skillrequest.controller;

import com.furelise.skillmanagement.common.dto.ApiResponse;
import com.furelise.skillmanagement.skillrequest.dto.BountyDisputeItem;
import com.furelise.skillmanagement.skillrequest.dto.BountyResolveRequest;
import com.furelise.skillmanagement.skillrequest.service.BountyService;
import com.furelise.skillmanagement.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.annotation.Secured;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin bounty dispute queue (BA FR-A1). Admin is the only exception path. */
@RestController
@RequestMapping("/api/v1/admin/bounty")
@Secured("ROLE_ADMIN_USER")
@RequiredArgsConstructor
public class AdminBountyController {

    private final BountyService bountyService;

    @GetMapping("/disputes")
    public ResponseEntity<ApiResponse<List<BountyDisputeItem>>> disputes() {
        return ResponseEntity.ok(ApiResponse.ok(bountyService.listDisputes()));
    }

    @PostMapping("/disputes/{claimId}/resolve")
    public ResponseEntity<ApiResponse<Void>> resolve(
            @AuthenticationPrincipal User admin,
            @PathVariable Long claimId,
            @RequestBody BountyResolveRequest request) {
        bountyService.resolveDispute(claimId, admin, request.decision(), request.note());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
