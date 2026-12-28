import { api } from './client';
import type { PagedResponse } from './users';

interface Amounts {
  grossAmount: number;
  platformFeeAmount: number;
  cashCollectedAmount: number;
  netAmount: number;
}

interface Settlement extends Amounts {
  settlementId: string;
  payeeType: 'MERCHANT' | 'DRIVER';
  payeeUserId: string;
  payeeName: string;
  direction: string;
  orderCount: number;
  settledBy: string;
  settledAt: string;
  note?: string;
}

interface SettlementDetail {
  settlement: Settlement;
  lines: (Amounts & { orderId: string; orderCode: string })[];
}

export const listSettlements = (page: number, payeeType?: string) =>
  api.get<PagedResponse<Settlement>>('/admin/settlements', { params: { page, size: 20, payeeType } });

export const getSettlement = (id: string) => api.get<{ data: SettlementDetail }>(`/admin/settlements/${id}`);
