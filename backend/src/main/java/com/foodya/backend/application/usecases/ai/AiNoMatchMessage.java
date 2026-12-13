package com.foodya.backend.application.usecases.ai;

import com.foodya.backend.application.dto.AiRelaxationTrace;

import java.util.List;

/**
 * Deterministic response when the relaxation ladder is exhausted.
 *
 * <p>The model is never invoked with an empty candidate set — that is exactly the situation in
 * which it invents a plausible dish. This message names the constraint that excluded
 * everything, so the customer knows what to change.
 */
public final class AiNoMatchMessage {

    private AiNoMatchMessage() {
    }

    public static String forRequest(String prompt, AiRelaxationTrace relaxation) {
        List<String> steps = relaxation == null ? List.of() : relaxation.steps();
        boolean vietnamese = looksVietnamese(prompt);
        String constraint = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        if (constraint == null) {
            return vietnamese
                    ? "Mình chưa tìm thấy món nào phù hợp trong thực đơn hiện tại."
                    : "I could not find a matching dish in the current catalog.";
        }
        return switch (constraint) {
            case "budget" -> vietnamese
                    ? "Không có món nào trong khoảng giá bạn đặt, kể cả sau khi mình đã mở rộng phạm vi."
                    : "Nothing matches your budget, even after widening the search.";
            case "rating" -> vietnamese
                    ? "Không có món nào đạt mức đánh giá bạn yêu cầu trong phạm vi giao hàng."
                    : "No dish meets your rating requirement within the delivery radius.";
            case "radius" -> vietnamese
                    ? "Không có nhà hàng nào trong bán kính giao hàng của bạn."
                    : "No restaurant is within your delivery radius.";
            default -> vietnamese
                    ? "Mình chưa tìm thấy món nào phù hợp."
                    : "I could not find a matching dish.";
        };
    }

    private static boolean looksVietnamese(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return false;
        }
        boolean nonAscii = prompt.chars().anyMatch(ch -> ch > 127);
        String lowered = prompt.toLowerCase();
        boolean commonWord = lowered.contains("khong")
                || lowered.contains("mon")
                || lowered.contains("quan")
                || lowered.contains("duoi")
                || lowered.contains("cho toi");
        return nonAscii || commonWord;
    }
}
