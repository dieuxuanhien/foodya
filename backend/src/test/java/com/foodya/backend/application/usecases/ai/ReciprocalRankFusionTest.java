package com.foodya.backend.application.usecases.ai;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * RRF is rank-based, so the expected scores are worked examples from the spec formula
 * {@code 1 / (k + rank)} with {@code k = 10}, not a recomputation of the implementation.
 */
class ReciprocalRankFusionTest {

    @Test
    void documentInBothListsOutranksDocumentInOnlyOneList() {
        UUID inBoth = id(1);
        UUID vectorOnly = id(2);

        Map<UUID, Double> fused = ReciprocalRankFusion.fuse(
                List.of(inBoth, vectorOnly),
                List.of(inBoth));

        assertThat(fused.keySet()).containsExactly(inBoth, vectorOnly);
        // 1/(10+1) twice, versus 1/(10+2) once.
        assertThat(fused.get(inBoth)).isCloseTo(2d / 11d, within(1e-9));
        assertThat(fused.get(vectorOnly)).isCloseTo(1d / 12d, within(1e-9));
    }

    @Test
    void tailOfBothListsMatchesItsWorkedExampleScore() {
        UUID inBothAtTail = id(1);
        UUID headOfOneList = id(2);

        // Tail is rank 11 in the vector list (head is prepended) and rank 10 in the lexical
        // list; the head appears only in the vector list, at rank 1.
        List<UUID> vectorRanks = withHead(headOfOneList, withPadding(inBothAtTail, 10));
        List<UUID> lexicalRanks = withPadding(inBothAtTail, 10);

        Map<UUID, Double> fused = ReciprocalRankFusion.fuse(vectorRanks, lexicalRanks);

        assertThat(fused.get(inBothAtTail)).isCloseTo(1d / 21d + 1d / 20d, within(1e-9));
        assertThat(fused.get(headOfOneList)).isCloseTo(1d / 11d, within(1e-9));
    }

    @Test
    void theDefaultConstantKeepsTheListSpreadUsable() {
        UUID head = id(1);
        UUID tail = id(20);
        List<UUID> twentyItems = new java.util.ArrayList<>();
        for (int rank = 1; rank <= 20; rank++) {
            twentyItems.add(id(rank));
        }

        Map<UUID, Double> fused = ReciprocalRankFusion.fuse(twentyItems, List.of());
        // 1/(10+20) divided by 1/(10+1) = 11/30, so the tail keeps ~37% of the head's score.
        assertThat(fused.get(tail) / fused.get(head)).isCloseTo(11d / 30d, within(1e-9));

        // The commonly copied constant of 60 flattens the same list to ~76% (61/80).
        Map<UUID, Double> flat = ReciprocalRankFusion.fuse(twentyItems, List.of(), 60);
        assertThat(flat.get(tail) / flat.get(head)).isCloseTo(61d / 80d, within(1e-9));
        assertThat(fused.get(tail) / fused.get(head)).isLessThan(flat.get(tail) / flat.get(head));
    }

    @Test
    void theFusionConstantIsTenByDefaultAndMovesTheOrderingWhenChanged() {
        UUID inBothAtTail = id(1);
        UUID headOfOneList = id(2);
        List<UUID> vectorRanks = new java.util.ArrayList<>();
        for (int rank = 1; rank <= 9; rank++) {
            vectorRanks.add(id(200 + rank));
        }
        vectorRanks.add(inBothAtTail);
        List<UUID> lexicalRanks = new java.util.ArrayList<>();
        lexicalRanks.add(headOfOneList);
        for (int rank = 2; rank <= 9; rank++) {
            lexicalRanks.add(id(300 + rank));
        }
        lexicalRanks.add(inBothAtTail);

        assertThat(ReciprocalRankFusion.DEFAULT_CONSTANT).isEqualTo(10);

        // k=10: the tail of both lists (2/20) beats the head of one (1/11).
        Map<UUID, Double> fusedK10 = ReciprocalRankFusion.fuse(vectorRanks, lexicalRanks);
        assertThat(fusedK10.get(inBothAtTail)).isGreaterThan(fusedK10.get(headOfOneList));

        // k=1: the same tail (2/11) loses to the head of one list (1/2).
        Map<UUID, Double> fusedK1 = ReciprocalRankFusion.fuse(vectorRanks, lexicalRanks, 1);
        assertThat(fusedK1.get(headOfOneList)).isGreaterThan(fusedK1.get(inBothAtTail));
    }

    @Test
    void duplicateRankEntriesAndEmptyListsAreSafe() {
        UUID only = id(1);

        Map<UUID, Double> fused = ReciprocalRankFusion.fuse(
                List.of(only, only),
                List.of());

        assertThat(fused).containsOnlyKeys(only);
        assertThat(fused.get(only)).isCloseTo(1d / 11d, within(1e-9));
    }

    private static List<UUID> withPadding(UUID tail, int size) {
        List<UUID> ranked = new java.util.ArrayList<>();
        for (int rank = 1; rank < size; rank++) {
            ranked.add(id(100 + rank));
        }
        ranked.add(tail);
        return ranked;
    }

    private static List<UUID> withHead(UUID head, List<UUID> rest) {
        List<UUID> ranked = new java.util.ArrayList<>();
        ranked.add(head);
        ranked.addAll(rest);
        return ranked;
    }

    private static UUID id(int value) {
        return UUID.fromString(String.format("00000000-0000-0000-0000-%012d", value));
    }
}
