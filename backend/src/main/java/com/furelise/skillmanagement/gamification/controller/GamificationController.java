package com.furelise.skillmanagement.gamification.controller;

import com.furelise.skillmanagement.common.dto.ApiResponse;
import com.furelise.skillmanagement.gamification.dto.CheckInResponse;
import com.furelise.skillmanagement.gamification.dto.EarnRuleItem;
import com.furelise.skillmanagement.gamification.dto.EarlyAccessResponse;
import com.furelise.skillmanagement.gamification.dto.GamificationMeResponse;
import com.furelise.skillmanagement.gamification.dto.PerkItem;
import com.furelise.skillmanagement.gamification.dto.PointsHistoryResponse;
import com.furelise.skillmanagement.gamification.dto.RedeemPerkRequest;
import com.furelise.skillmanagement.gamification.dto.RedeemPerkResponse;
import com.furelise.skillmanagement.gamification.service.GamificationService;
import com.furelise.skillmanagement.gamification.service.PointsService;
import com.furelise.skillmanagement.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Gamification API (BA FR-G1..G5). All endpoints authenticated. */
@RestController
@RequestMapping("/api/v1/gamification")
@RequiredArgsConstructor
public class GamificationController {

    private final GamificationService gamificationService;
    private final PointsService pointsService;

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<GamificationMeResponse>> me(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.ok(gamificationService.getMe(user)));
    }

    @PostMapping("/check-in")
    public ResponseEntity<ApiResponse<CheckInResponse>> checkIn(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.ok(gamificationService.checkIn(user)));
    }

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<PointsHistoryResponse>> history(
            @AuthenticationPrincipal User user,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize,
            @RequestParam(value = "type", required = false) String type) {
        return ResponseEntity.ok(ApiResponse.ok(
                pointsService.history(user.getId(), page, pageSize, type)));
    }

    @GetMapping("/perks")
    public ResponseEntity<ApiResponse<List<PerkItem>>> perks(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.ok(gamificationService.listPerks(user)));
    }

    @PostMapping("/perks/{code}/redeem")
    public ResponseEntity<ApiResponse<RedeemPerkResponse>> redeem(
            @AuthenticationPrincipal User user,
            @PathVariable String code,
            @RequestBody(required = false) RedeemPerkRequest request) {
        Long skillId = request == null ? null : request.skillId();
        return ResponseEntity.ok(ApiResponse.ok(
                gamificationService.redeem(user, code, skillId)));
    }

    @GetMapping("/early-access/me")
    public ResponseEntity<ApiResponse<EarlyAccessResponse>> earlyAccess(
            @AuthenticationPrincipal User user) {
        return ResponseEntity.ok(ApiResponse.ok(new EarlyAccessResponse(
                gamificationService.hasEarlyAccess(user.getId()))));
    }

    @GetMapping("/earn-rules")
    public ResponseEntity<ApiResponse<List<EarnRuleItem>>> earnRules() {
        return ResponseEntity.ok(ApiResponse.ok(gamificationService.earnRules()));
    }
}
