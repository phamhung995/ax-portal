package com.furelise.skillmanagement.skillrequest.dto;

import java.util.List;

public record SkillRequestCreateRequest(
        String title,
        String description,
        List<String> hashtags,
        /** Optional bounty stake in points (50-5000, BA §11); null/0 = none. */
        Integer bountyPoints
) {
    public SkillRequestCreateRequest(String title, String description, List<String> hashtags) {
        this(title, description, hashtags, null);
    }
}
