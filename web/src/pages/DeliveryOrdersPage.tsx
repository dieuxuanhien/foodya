import { useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { batchStops } from './batchStops';
import { listBatches, getBatch, triggerCycle } from '../api/orders-delivery';
import { ConfirmModal, EmptyState, LoadingCenter, PageHeader, StatusBadge, formatDate } from '../components/ui';

export default function DeliveryOrdersPage() {
  const client = useQueryClient();
  const [id, select] = useState('');
  const [confirm, setConfirm] = useState(false);
  const list = useQuery({ queryKey: ['admin-batches'], queryFn: listBatches, refetchInterval: 30000 });
  const detail = useQuery({ queryKey: ['admin-batches', id], queryFn: () => getBatch(id), enabled: !!id, refetchInterval: 15000 });
  const run = useMutation({
    mutationFn: triggerCycle,
    onSuccess: () => {
      setConfirm(false);
      for (const key of ['admin-batches', 'admin-orders', 'admin-order-detail']) {
        client.invalidateQueries({ queryKey: [key] });
      }
    },
  });
  const cycle = run.data?.data.data;
  const batch = detail.data?.data.data;
  const rows = list.data?.data.data ?? [];
  const route = batch ? batchStops(batch) : null;
  return (
    <div className="page-content">
      <PageHeader
        title="Delivery Batches"
        subtitle="Assign eligible orders and monitor driver progress"
        actions={
          <>
            <button className="btn btn-ghost" onClick={() => list.refetch()}>
              Refresh
            </button>
            <button className="btn btn-primary" disabled={run.isPending} onClick={() => setConfirm(true)}>
              Run dispatch cycle
            </button>
          </>
        }
      />
      {cycle && (
        <p className="card-header" role="status">
          {cycle.batchesCreated} batches · {cycle.ordersAssigned} orders in batches · {cycle.singleAssigned} single
          assignments · {cycle.droppedOrders} sent to fallback · {cycle.solverTimeMs} ms
        </p>
      )}
      <div className="card">
        {list.isLoading ? (
          <LoadingCenter />
        ) : list.isError ? (
          <EmptyState title="Could not load batches" />
        ) : !rows.length ? (
          <EmptyState title="No batches yet" />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Batch</th>
                  <th>Driver ID</th>
                  <th>Status</th>
                  <th>Distance</th>
                  <th>Created</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.batchId}>
                    <td className="font-mono" title={row.batchId}>
                      {row.batchId.slice(0, 8)}
                    </td>
                    <td>{row.driverUserId ?? 'Unassigned'}</td>
                    <td>
                      <StatusBadge status={row.status} />
                    </td>
                    <td>
                      {row.totalDistanceMeters == null ? '—' : (row.totalDistanceMeters / 1000).toFixed(2) + ' km'}
                    </td>
                    <td>{formatDate(row.createdAt)}</td>
                    <td>
                      <button className="btn btn-ghost btn-sm" onClick={() => select(row.batchId)}>
                        Details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {id && (
        <div className="modal-backdrop" onClick={() => select('')}>
          <div className="modal wide-modal" onClick={(e) => e.stopPropagation()}>
            <h2 className="modal-title">Batch {id}</h2>
            {detail.isLoading ? (
              <LoadingCenter />
            ) : !batch ? (
              <EmptyState title="Could not load details" />
            ) : (
              <>
                <p>
                  Started {formatDate(batch.startedAt)} · Completed {formatDate(batch.completedAt)}
                </p>
                {route ? (
                  <div className="table-wrap">
                    <table aria-label="Planned stop sequence">
                      <thead>
                        <tr><th>Stop</th><th>Action</th><th>Order ID</th><th>ETA</th><th>Actual</th><th>Order status</th></tr>
                      </thead>
                      <tbody>
                        {route.map(({ item, pickup, routeIndex }) => (
                          <tr key={routeIndex}>
                            <td>{routeIndex + 1}</td>
                            <td>{pickup ? 'Pick up' : 'Deliver'}</td>
                            <td>{item.orderId}</td>
                            <td>{formatDate(pickup ? item.estimatedPickupAt : item.estimatedDeliveryAt)}</td>
                            <td>{formatDate(pickup ? item.actualPickupAt : item.actualDeliveryAt)}</td>
                            <td><StatusBadge status={item.itemStatus} /></td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                ) : (
                  <>
                    <p>Full route unavailable. Pickup and delivery positions are numbered separately.</p>
                    <div className="table-wrap">
                      <table>
                        <thead>
                          <tr>
                            <th>Order ID</th>
                            <th>Pickup</th>
                            <th>Delivery</th>
                            <th>Status</th>
                          </tr>
                        </thead>
                        <tbody>
                          {batch.items.map((item) => (
                            <tr key={item.id}>
                              <td>{item.orderId}</td>
                              <td>
                                #{item.pickupIndex + 1} ·{' '}
                                {item.actualPickupAt
                                  ? formatDate(item.actualPickupAt)
                                  : 'ETA ' + formatDate(item.estimatedPickupAt)}
                              </td>
                              <td>
                                #{item.deliveryIndex + 1} ·{' '}
                                {item.actualDeliveryAt
                                  ? formatDate(item.actualDeliveryAt)
                                  : 'ETA ' + formatDate(item.estimatedDeliveryAt)}
                              </td>
                              <td>
                                <StatusBadge status={item.itemStatus} />
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </>
                )}
              </>
            )}
            <div className="modal-footer">
              <button className="btn btn-primary" onClick={() => select('')}>
                Close
              </button>
            </div>
          </div>
        </div>
      )}
      {confirm && (
        <ConfirmModal
          title="Run dispatch cycle?"
          message="This may assign eligible orders to available drivers immediately."
          onConfirm={() => run.mutate()}
          onCancel={() => setConfirm(false)}
          loading={run.isPending}
        />
      )}
    </div>
  );
}
