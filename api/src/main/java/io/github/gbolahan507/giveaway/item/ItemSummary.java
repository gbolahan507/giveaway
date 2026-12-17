package io.github.gbolahan507.giveaway.item;

import java.time.Instant;
import java.util.UUID;

public record ItemSummary(
        UUID id,
        String title,
        Category category,
        String area,
        ItemStatus status,
        String postedByName,
        Instant postedAt
) {

}
