package com.furelise.skillmanagement.skillrequest.controller;

import com.furelise.skillmanagement.common.dto.ApiResponse;
import com.furelise.skillmanagement.skillrequest.dto.BountyClaimItem;
import com.furelise.skillmanagement.skillrequest.dto.BountyClaimRequest;
import com.furelise.skillmanagement.skillrequest.dto.BountyReasonRequest;
import com.furelise.skillmanagement.skillrequest.dto.BountyStakeRequest;
import com.furelise.skillmanagement.skillrequest.service.BountyService;
import com.furelise.skillmanagement.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Bounty endpoints under /api/v1/skill-requests (BA FR-B1..B6). */
@RestController
@RequestMapping("/api/v1/skill-requests")
@RequiredArgsConstructor
public class BountyController {

    private final BountyService bountyService;

    /** Stake / re-stake a bounty on an existing request (creator only). */
    @PostMapping("/{id}/bounty")
    public ResponseEntity<ApiResponse<Void>> stake(
            @AuthenticationPrincipal User user,
            @PathVariable Long id,
            @RequestBody BountyStakeRequest request) {
        bountyService.stake(id, user, request.points() == null ? 0 : request.points());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    /** Claim the bounty with a skill (BUILD/MATCH decided server-side). */
    @PostMapping("/{id}/claims")
    public ResponseEntity<ApiResponse<Long>> claim(
            @AuthenticationPrincipal User user,
            @PathVariable Long id,
            @RequestBody BountyClaimRequest request) {
        Long claimId = bountyService.claim(id, request.skillId(), user);
        return ResponseEntity.status(201).body(ApiResponse.ok(claimId));
    }

    @GetMapping("/{id}/claims")
    public ResponseEntity<ApiResponse<List<BountyClaimItem>>> claims(
            @AuthenticationPrincipal User user,
            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(bountyService.listClaims(id, user)));
    }

    @PostMapping("/claims/{claimId}/accept")
    public ResponseEntity<ApiResponse<Void>> accept(
            @AuthenticationPrincipal User user,
            @PathVariable Long claimId) {
        bountyService.acceptClaim(claimId, user);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @PostMapping("/claims/{claimId}/reject")
    public ResponseEntity<ApiResponse<Void>> reject(
            @AuthenticationPrincipal User user,
            @PathVariable Long claimId,
            @RequestBody(required = false) BountyReasonRequest request) {
        bountyService.rejectClaim(claimId, user, request == null ? null : request.reason());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @PostMapping("/claims/{claimId}/dispute")
    public ResponseEntity<ApiResponse<Void>> dispute(
            @AuthenticationPrincipal User user,
            @PathVariable Long claimId,
            @RequestBody(required = false) BountyReasonRequest request) {
        bountyService.disputeClaim(claimId, user, request == null ? null : request.reason());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
