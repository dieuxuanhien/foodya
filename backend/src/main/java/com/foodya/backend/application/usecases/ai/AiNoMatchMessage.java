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
        boolean vietnamese = looksVietnamese(prompt);
        String constraint = pickStatedConstraint(relaxation);
        if (constraint == null) {
            return vietnamese
                    ? "Mình chưa tìm thấy món nào phù hợp trong thực đơn hiện tại."
                    : "I could not find a matching dish in the current catalog.";
        }
        return switch (constraint) {
            case "dish" -> vietnamese
                    ? "Mình chưa tìm thấy đúng món bạn yêu cầu ở các quán đang mở trong phạm vi tìm kiếm."
                    : "I couldn't find that dish at an open restaurant in the search area.";
            case "budget" -> vietnamese
                    ? "Mình chưa tìm thấy món phù hợp trong khoảng giá bạn đặt. Bạn muốn thử mức giá khác không?"
                    : "Nothing matched within your budget. Would you like to try a different price range?";
            case "rating" -> vietnamese
                    ? "Không có món nào đạt mức đánh giá bạn yêu cầu trong phạm vi giao hàng."
                    : "No dish meets your rating requirement within the delivery radius.";
            case "radius" -> vietnamese
                    ? "Không có nhà hàng nào trong bán kính giao hàng của bạn."
                    : "No restaurant is within your delivery radius.";
            case "dietary" -> vietnamese
                    ? "Mình chưa tìm thấy món nào phù hợp với yêu cầu ăn uống của bạn trong thực đơn hiện tại."
                    : "I could not find a dish that matches your dietary requirement in the current catalog.";
            default -> vietnamese
                    ? "Mình chưa tìm thấy món nào phù hợp."
                    : "I could not find a matching dish.";
        };
    }

    /**
     * Names a constraint the customer actually stated. The ladder's dropped steps are the wrong
     * source: when nothing matched after every rung, the last drop is the *widest* relaxation,
     * not necessarily something the customer asked for — blaming an unstated budget is how a
     * seafood-exclusion request came back as "nothing in your price range".
     */
    private static String pickStatedConstraint(AiRelaxationTrace relaxation) {
        if (relaxation == null || relaxation.statedConstraints().isEmpty()) {
            return null;
        }
        List<String> stated = relaxation.statedConstraints();
        for (String candidate : List.of("dish", "budget", "rating", "dietary", "radius")) {
            if (stated.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    static boolean looksVietnamese(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return false;
        }
        boolean nonAscii = prompt.chars().anyMatch(ch -> ch > 127);
        String lowered = prompt.toLowerCase();
        boolean commonWord = lowered.contains("khong")
                || lowered.contains("gan day")
                || lowered.contains("mon")
                || lowered.contains("quan")
                || lowered.contains("duoi")
                || lowered.contains("cho toi");
        return nonAscii || commonWord;
    }
}
