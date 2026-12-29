import type { Batch } from '../api/orders-delivery';

type Stop = {
  item: Batch['items'][number];
  pickup: boolean;
  routeIndex: number;
};

// Older batches had independent pickup and delivery lists. Never imply an order between
// them without a complete, consistent set of positions from the solver.
export function batchStops(batch: Batch): Stop[] | null {
  const byOrder = new Map(batch.items.map(item => [item.orderId, item]));
  const stops: Stop[] = [];
  if (!byOrder.size || byOrder.size !== batch.items.length) return null;
  for (const pickup of [true, false]) {
    const sequence = pickup ? batch.pickupSequence : batch.deliverySequence;
    if (!sequence) return null;
    let points: unknown;
    try {
      points = JSON.parse(sequence);
    } catch {
      return null;
    }
    if (!Array.isArray(points) || points.length !== byOrder.size) return null;
    const seen = new Set<string>();
    for (const point of points) {
      const item = byOrder.get(point?.orderId);
      if (!item || seen.has(item.orderId) || !Number.isInteger(point.routeIndex)) return null;
      seen.add(item.orderId);
      stops.push({ item, pickup, routeIndex: point.routeIndex });
    }
  }
  stops.sort((a, b) => a.routeIndex - b.routeIndex);
  const collected = new Set<string>();
  for (const [index, stop] of stops.entries()) {
    if (index !== stop.routeIndex) return null;
    if (stop.pickup) collected.add(stop.item.orderId);
    else if (!collected.has(stop.item.orderId)) return null;
  }
  return stops;
}
