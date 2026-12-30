import { api } from './client';

export interface WalletAccount {
  walletId: string | null;
  ownerUserId: string;
  ownerName: string;
  ownerRole: 'MERCHANT' | 'DRIVER' | 'CUSTOMER';
  walletType: 'MERCHANT' | 'MAIN' | 'ADVANCE' | 'CUSTOMER';
  balance: number;
  currencyCode: string;
  updatedAt?: string;
}

export interface WalletTransaction {
  transactionId: string;
  walletId: string;
  walletType: string;
  transactionType: string;
  amount: number;
  balanceAfter: number;
  orderId?: string;
  counterpartyId?: string;
  paymentTransactionId?: string;
  description?: string;
  createdAt: string;
}

export interface WithdrawalRequest {
  requestId: string;
  walletId: string;
  ownerUserId: string;
  ownerName: string;
  ownerRole: 'MERCHANT' | 'DRIVER' | 'CUSTOMER';
  walletType: string;
  amount: number;
  bankCode: string;
  bankName: string;
  accountName: string;
  accountNumber: string;
  status: 'PENDING' | 'PROCESSING' | 'PAID' | 'REJECTED' | 'CANCELLED';
  requestedAt: string;
  processedAt?: string;
  processedBy?: string;
  rejectionReason?: string;
  receiptId?: string;
  bankTransactionId?: string;
  note?: string;
  transferredAt?: string;
  transferStartedAt?: string;
  transferStartedBy?: string;
  sePayPayout?: boolean;
}

export const getWalletAccounts = (ownerRole?: string) =>
  api.get<{ data: WalletAccount[] }>('/admin/wallets', { params: { ownerRole } });

export const getWalletTransactions = (ownerUserId: string, walletType: string) =>
  api.get<{ data: WalletTransaction[] }>(`/admin/wallets/${ownerUserId}/transactions`, {
    params: { walletType, limit: 100 },
  });

export const getWithdrawals = (status?: string) =>
  api.get<{ data: WithdrawalRequest[] }>('/admin/wallet-withdrawals', { params: { status } });

export type TransferEvidence = Pick<WithdrawalRequest, 'bankCode' | 'accountNumber' | 'accountName' | 'amount'>;

export const payWithdrawal = (id: string, bankTransactionId: string, evidence: TransferEvidence, note?: string) =>
  api.post<{ data: WithdrawalRequest }>(`/admin/wallet-withdrawals/${id}/pay`, { ...evidence, bankTransactionId, note });

export const beginWithdrawalTransfer = (id: string) =>
  api.post<{ data: WithdrawalRequest }>(`/admin/wallet-withdrawals/${id}/begin-transfer`);

export const rejectWithdrawal = (id: string, reason: string, noTransferConfirmed: boolean) =>
  api.post<{ data: WithdrawalRequest }>(`/admin/wallet-withdrawals/${id}/reject`, { reason, noTransferConfirmed });

export const submitSePayPayout = (id: string) =>
  api.post<{ data: WithdrawalRequest }>(`/admin/wallet-withdrawals/${id}/sepay`);
