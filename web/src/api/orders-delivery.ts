import { api } from './client';

export interface Batch {
  batchId: string;
  driverUserId: string;
  status: string;
  totalDistanceMeters?: number;
  totalDurationSeconds?: number;
  createdAt: string;
  startedAt?: string;
  completedAt?: string;
  pickupSequence?: string | null;
  deliverySequence?: string | null;
  items: {
    id: string;
    orderId: string;
    pickupIndex: number;
    deliveryIndex: number;
    actualPickupAt?: string;
    actualDeliveryAt?: string;
    estimatedPickupAt?: string;
    estimatedDeliveryAt?: string;
    itemStatus: string;
  }[];
}

interface Cycle {
  batchesCreated: number;
  ordersAssigned: number;
  singleAssigned: number;
  droppedOrders: number;
  solverTimeMs: number;
}

export const listBatches = () => api.get<{ data: Batch[] }>('/admin/batches');
export const getBatch = (id: string) => api.get<{ data: Batch }>(`/admin/batches/${id}`);
export const triggerCycle = () => api.post<{ data: Cycle }>('/admin/batches/trigger-cycle');
