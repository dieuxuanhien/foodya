import test from 'node:test';
import assert from 'node:assert/strict';
import { reviewBankRecord, emptyRecord } from '../src/pages/withdrawalReview.ts';

const request = { bankCode: 'ABC', accountName: 'Đặng Tú', accountNumber: '00123', amount: 35000 };
const receipt = { bankCode: 'abc', accountName: 'DANG   TU', accountNumber: '00 123', amount: '35000' };

test('permits unaccented bank display names, case differences and spaces', () => {
  assert.equal(reviewBankRecord(request, receipt).matches, true);
});
test('incomplete evidence does not authorize recording a transfer', () => {
  assert.equal(reviewBankRecord(request, emptyRecord).matches, false);
  assert.equal(reviewBankRecord(request, { ...receipt, accountName: ' ' }).matches, false);
});
test('flags all mismatched values without discarding leading zeroes', () => {
  const result = reviewBankRecord(request, {
    bankCode: 'BCD', accountNumber: '123', accountName: 'Dang Tuong', amount: '35001',
  });
  assert.equal(result.matches, false);
  assert.deepEqual(result.mismatches, ['Bank code', 'Account number', 'Account holder', 'Amount in VND']);
});
test('rejects amounts that depend on implicit numeric conversion', () => {
  for (const amount of ['35e3', '35,000', '35000.00', '-35000']) {
    assert.equal(reviewBankRecord(request, { ...receipt, amount }).matches, false);
  }
});
