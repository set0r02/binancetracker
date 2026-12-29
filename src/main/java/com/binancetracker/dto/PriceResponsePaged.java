package com.binancetracker.dto;

import java.util.List;

public record PriceResponsePaged(
        List<PriceResponse> items,
        int page,
        int size,
        long totalElements,
        boolean hasNext
) {
}
