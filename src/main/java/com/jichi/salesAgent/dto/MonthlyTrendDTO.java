package com.jichi.salesAgent.dto;

import java.math.BigDecimal;

public record MonthlyTrendDTO(
        String month,
        BigDecimal totalAmount,
        Integer orderCount
) {}
