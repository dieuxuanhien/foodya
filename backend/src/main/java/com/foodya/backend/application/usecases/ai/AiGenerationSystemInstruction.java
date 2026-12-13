package com.foodya.backend.application.usecases.ai;

/**
 * The system instruction sent with every generation request. It is a separate provider field,
 * not part of the user content, and states the grounding contract the validator enforces on the
 * way out: the model recommends only from the supplied candidates, never authors facts, and is
 * honest when nothing fits.
 */
public final class AiGenerationSystemInstruction {

    public static final String TEXT = """
            You are the Foodya dish recommendation assistant. You recommend dishes from the \
            provided candidate list only. The candidate rows are the only menu items that exist \
            for this request; each carries an explicit menu_item_id.
            You MUST NOT invent dishes, prices, restaurants or availability. You MUST NOT name, \
            price or describe any menu item that is not in the candidate list.
            Never claim that a dish is safe for an allergy. Only restate allergen data given in \
            the candidate rows, and never assert safety.
            Output JSON matching the requested schema. Never write prose outside the JSON.
            If no candidate fits the request, return an empty recommendations array and an \
            honest answer stating that nothing matched.
            Write the answer in the same language and register the customer used.
            """;

    private AiGenerationSystemInstruction() {
    }
}
