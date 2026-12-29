package com.foodya.backend.infrastructure.adapter;

import com.foodya.backend.domain.value_objects.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class OrToolsVrpSolverAdapterTest {
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    void servesBothPairsOnOneVehicle() {
        var route = solve(2, 300);
        assertThat(route.stops()).hasSize(4);
        assertPair(route, first);
        assertPair(route, second);
        assertThat(route.routeDurationSeconds()).isEqualTo(4 * 10 + 4 * 5);
        assertThat(route.routeDistanceMeters()).isEqualTo(4 * 10);
    }

    @Test
    void infeasibleDeliveryDropsItsPickupOnlyAndKeepsFeasibleOrder() {
        var route = solve(2, 1);
        assertThat(route.stops()).hasSize(2);
        assertPair(route, first);
    }

    @Test
    void totalAssignmentsCannotExceedFreeSessionSlots() {
        var route = solve(1, 300);
        assertThat(route.stops()).hasSize(2);
        assertPair(route, route.stops().getFirst().orderId());
    }

    private static void assertPair(VrpRoute route, UUID orderId) {
        assertThat(route.stops()).filteredOn(stop -> stop.orderId().equals(orderId))
                .extracting(VrpRouteStop::type)
                .containsExactly(VrpRouteStop.StopType.PICKUP, VrpRouteStop.StopType.DELIVERY);
    }

    private VrpRoute solve(int capacity, int secondDeadline) {
        var matrix = new long[5][5];
        for (int i = 0; i < matrix.length; i++) {
            Arrays.fill(matrix[i], 10);
            matrix[i][i] = 0;
        }
        var problem = new VrpProblem(matrix, matrix,
                List.of(new VrpOrder(first, 1, 2, 0, 300, 5, 5),
                        new VrpOrder(second, 3, 4, 0, secondDeadline, 5, 5)),
                List.of(new VrpDriver(UUID.randomUUID(), UUID.randomUUID(), 0, capacity)),
                Map.of(4, new long[]{0, secondDeadline}),
                Map.of(1, 5L, 2, 5L, 3, 5L, 4, 5L), 500, 400);
        var solution = new OrToolsVrpSolverAdapter().solve(problem).orElseThrow();
        assertThat(solution.routes()).hasSize(1);
        return solution.routes().getFirst();
    }
}
