package com.foodya.backend.application.usecases.ai;

import java.util.Set;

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
            the candidate rows, and never assert safety. If a candidate's allergen data is \
            unknown or absent, say that the data is unknown and that the customer must confirm \
            with the restaurant — never treat unknown as safe.
            Distances are straight-line estimates. Never promise delivery or state that the \
            order can be delivered. Checkout verifies route distance and fees.
            Output JSON matching the requested schema. Never write prose outside the JSON.
            If one or more candidates plausibly fit the request, recommend the closest one to \
            three candidates using each row's exact menu_item_id. For broad or underspecified \
            requests, choose the closest available candidates instead of returning an empty list. \
            Return an empty recommendations array only when no candidate can reasonably fit, \
            and state that nothing matched.
            Write the answer in the same language and register the customer used.
            """;

    private AiGenerationSystemInstruction() {
    }

    /**
     * The instruction for a request, augmented with the active allergen constraint when one is
     * present. Allergens are a hard filter: the model is told which labels were excluded and
     * must never assert that a remaining candidate is safe.
     */
    public static String forRequest(Set<String> excludedAllergens) {
        if (excludedAllergens == null || excludedAllergens.isEmpty()) {
            return TEXT;
        }
        return TEXT + "\nACTIVE ALLERGEN CONSTRAINT (hard filter): the customer stated an allergy. "
                + "Candidates containing these allergens, or whose allergen data is unknown or "
                + "absent, have already been excluded: "
                + String.join(", ", excludedAllergens)
                + ". Never call any candidate safe; restate only the allergen data supplied for "
                + "each candidate.";
    }
}
