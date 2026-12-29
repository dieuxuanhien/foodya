import assert from 'node:assert/strict';
import test from 'node:test';
import { batchStops } from '../src/pages/batchStops.ts';

const batch = {
  items: [{ orderId: 'a' }, { orderId: 'b' }],
  pickupSequence: JSON.stringify([{ orderId: 'b', routeIndex: 2 }, { orderId: 'a', routeIndex: 0 }]),
  deliverySequence: JSON.stringify([{ orderId: 'a', routeIndex: 1 }, { orderId: 'b', routeIndex: 3 }]),
};

test('interleaves both kinds of stops by their actual route positions', () => {
  const ordered = batchStops(batch);
  assert.deepEqual(ordered.map(s => [s.item.orderId, s.pickup]),
    [['a', true], ['a', false], ['b', true], ['b', false]]);
});

test('legacy and invalid positions use the per-order view', () => {
  for (const pickupSequence of [
    null, 'invalid', '[]', '[null,null]', '[{"orderId":"a"},{"orderId":"b"}]',
    '[{"orderId":"b","routeIndex":0},{"orderId":"a","routeIndex":2}]',
    '[{"orderId":"a","routeIndex":0},{"orderId":"a","routeIndex":2}]',
    '[{"orderId":"a","routeIndex":0},{"orderId":"b","routeIndex":1}]',
  ]) {
    assert.equal(batchStops({ ...batch, pickupSequence }), null);
  }
});
