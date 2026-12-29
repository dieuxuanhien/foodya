import type { WithdrawalRequest } from '../api/wallets';

export const receiptFields = {
  bankCode: 'Bank code',
  accountNumber: 'Account number',
  accountName: 'Account holder',
  amount: 'Amount in VND',
};

type Field = keyof typeof receiptFields;
export type BankRecord = Record<Field, string>;
export const emptyRecord: BankRecord = { bankCode: '', accountNumber: '', accountName: '', amount: '' };

function recipient(name: string) {
  return name.trim().toUpperCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/Đ/g, 'D').replace(/\s+/g, ' ');
}

// Compare against the declared bank account holder, who may differ from the shop's display name.
export function reviewBankRecord(request: Pick<WithdrawalRequest, Field>, input: BankRecord) {
  const mismatches: string[] = [];
  const complete = Object.values(input).every(value => value.trim().length > 0);
  if (input.bankCode.trim() && input.bankCode.trim().toUpperCase() !== request.bankCode.trim().toUpperCase()) {
    mismatches.push(receiptFields.bankCode);
  }
  if (input.accountNumber.trim() && input.accountNumber.replace(/\s/g, '') !== request.accountNumber.replace(/\s/g, '')) {
    mismatches.push(receiptFields.accountNumber);
  }
  if (input.accountName.trim() && recipient(input.accountName) !== recipient(request.accountName)) {
    mismatches.push(receiptFields.accountName);
  }
  const amount = input.amount.trim();
  if (amount && (!/^\d+$/.test(amount) || !Number.isSafeInteger(Number(amount)) || Number(amount) !== request.amount)) {
    mismatches.push(receiptFields.amount);
  }
  return { matches: complete && mismatches.length === 0, mismatches };
}
